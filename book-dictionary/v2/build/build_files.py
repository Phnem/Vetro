"""Book files (links to epub/fb2/txt/pdf) for api.vetrostudio.bid: quality gate over vetro_book_files.sqlite -> D1 SQL.

Reads the finder's database read-only and publishes only links that pass:
  * Wikisource: fb2 is dropped (ws-export has no such format: HTTP 400); every page is checked through the MediaWiki API
    (exists, is a work and not an author/disambiguation page, the author matches, an editions list is narrowed to one edition);
  * Internet Archive: allow list only — a library scan of a work published not later than 1930. Community uploads carry
    self-declared licences and contain pirated books, so they are never published;
  * Project Gutenberg, Standard Ebooks: as found.
Everything rejected goes to excluded.csv with the reason.

Usage (from the repository root):
  python book-dictionary/v2/build/build_files.py --files book-dictionary/vetro_book_files.sqlite \
      --index book-dictionary/vetro_index.sqlite --master book-dictionary/vetro_books.sqlite --out book-dictionary/v2/out/files \
      [--server-missing missing.json]      # ids that have files but no row in D1 `works`
Then:  wrangler d1 execute vetro-books --remote --file <out>/schema.sql, data-*.sql, works-extra.sql, swap.sql
"""
from __future__ import annotations

import argparse
import collections
import concurrent.futures as cf
import csv
import json
import os
import re
import sqlite3
import subprocess
import time
import urllib.parse
import urllib.request

import build_index as bi
import build_server_data as bs

UA = "VetroCatalogCheck/1.0"
PD_YEAR = 1930  # US public domain: published before 1931 (as of 2026)
ROWS_PER_STATEMENT = 100
ROWS_PER_FILE = 10000
LANGS = {"german": "de", "french": "fr", "dut": "nl", "nld": "nl", "ita": "it", "lat": "la", "ara": "ar", "nepali": "ne",
         "ger": "de", "fre": "fr", "spa": "es", "eng": "en", "rus": "ru", "zho": "zh", "chi": "zh", "epo": "eo", "und": "unknown"}

INSTITUTIONS = {"americana", "toronto", "cornell", "biodiversity", "cdl", "michigan_books", "europeanlibraries",
                "library_of_congress", "columbiauniversitylibraries", "bostonpubliclibrary", "gettyresearchinstitute",
                "nhml_london", "darwinslibrary", "botanicus", "harvard", "newyorkpubliclibrary", "princetontheologicalseminary",
                "universityofillinoisurbanachampaign", "robarts", "digitallibraryindia", "jaigyan"}
PIRACY_MARKS = ("libgen", "library genesis", "z-lib", "zlibrary", "z-library", "dokumen.pub", "b-ok.org", "flibusta", "pdfdrive")


def norm(text: str | None) -> str:
    return " ".join(re.findall(r"[0-9a-zа-я]+", (text or "").lower().replace("ё", "е")))


def as_list(v):
    return v if isinstance(v, list) else ([v] if v else [])


class Cache:
    """Append-only JSON lines: a re-run does not ask the site again."""

    def __init__(self, path):
        self.path, self.data = path, {}
        if os.path.exists(path):
            with open(path, encoding="utf-8") as f:
                for line in f:
                    r = json.loads(line)
                    self.data[r["k"]] = r["v"]
        self.file = open(path, "a", encoding="utf-8")

    def put(self, k, v):
        self.data[k] = v
        self.file.write(json.dumps({"k": k, "v": v}, ensure_ascii=False) + "\n")
        self.file.flush()


# --- Wikisource ---------------------------------------------------------------------------------------------------------

def api_query(lang, titles):
    params = {"action": "query", "prop": "revisions|pageprops", "rvprop": "content", "rvslots": "main", "redirects": "1",
              "titles": "|".join(titles), "format": "json", "formatversion": "2", "maxlag": "5"}
    pages, normalized, redirects, cont = {}, {}, {}, {}
    while True:
        body = urllib.parse.urlencode({**params, **cont}).encode()
        data = None
        for attempt in range(6):
            try:
                req = urllib.request.Request(f"https://{lang}.wikisource.org/w/api.php", data=body, headers={"User-Agent": UA})
                with urllib.request.urlopen(req, timeout=90) as res:
                    data = json.load(res)
                if "error" not in data:
                    break
            except Exception:  # network or 429: wait and repeat
                data = None
            time.sleep(5 * (attempt + 1))
        if not data or "query" not in data:
            raise SystemExit(f"{lang}.wikisource API does not answer; re-run later (progress is cached)")
        q = data["query"]
        normalized.update({n["from"]: n["to"] for n in q.get("normalized", [])})
        redirects.update({r["from"]: r["to"] for r in q.get("redirects", [])})
        for p in q.get("pages", []):
            page = pages.setdefault(p["title"], {"ns": p.get("ns", 0), "missing": bool(p.get("missing") or p.get("invalid")),
                                                 "disamb": False, "text": "", "len": 0})
            if "disambiguation" in (p.get("pageprops") or {}):
                page["disamb"] = True
            revs = p.get("revisions")
            if revs:
                text = revs[0].get("slots", {}).get("main", {}).get("content", "")
                page["text"], page["len"] = text[:8000], len(text)
        if "continue" not in data:
            break
        cont = data["continue"]
    out = {}
    for title in titles:
        final = normalized.get(title, title)
        for _ in range(4):
            final = redirects.get(final, final)
        out[title] = {"final": final, **pages.get(final, {"ns": 0, "missing": True, "disamb": False, "text": "", "len": 0})}
    return out


def fetch_pages(cache, lang, titles):
    todo = sorted({t for t in titles if f"{lang}:{t}" not in cache.data})
    for i in range(0, len(todo), 50):
        for title, page in api_query(lang, todo[i:i + 50]).items():
            cache.put(f"{lang}:{title}", page)
        if i // 50 % 20 == 0:
            print(f"  {lang}.wikisource: {i + len(todo[i:i + 50])}/{len(todo)}", flush=True)
        time.sleep(0.5)


EDITIONS = re.compile(r"\{\{\s*(список редакций|редакции|versions|translations)\b", re.I)
DISAMB = re.compile(r"\{\{\s*(неоднозначность|многозначность|disambig\w*)\b", re.I)
NON_FREE = re.compile(r"\{\{\s*(copyvio|copyright violation|защищено авторским правом|несвободный\w*|нарушение авторских прав)\b", re.I)
LIST_LINK = re.compile(r"^[*#].*?\[\[\s*([^\]|#]+)", re.M)
HEADER_FIELD = re.compile(r"^\s*\|\s*(автор|переводчик|author|translator|contributor|override_author|override_translator)\s*=(.*)$",
                          re.I | re.M)


def page_state(page):
    if page["missing"]:
        return "page_missing"
    if page["ns"] != 0:
        return "not_a_work_page"
    if NON_FREE.search(page["text"]):
        return "non_free_on_wikisource"
    if EDITIONS.search(page["text"]):
        return "editions_list"
    if page["disamb"] or DISAMB.search(page["text"]):
        return "disambiguation"
    if page["len"] < 150 and not any(m in page["text"] for m in ("<pages", "{{:", "[[")):
        return "empty_page"
    return "ok"


def first_edition(page):
    """First listed edition of a work: a link in a bullet line that stays in the main namespace."""
    for m in LIST_LINK.finditer(page["text"]):
        target = m.group(1).strip()
        if target.startswith("/"):
            return page["final"] + target.rstrip("/")
        if ":" not in target.split("/")[0].split(" ")[0]:
            return target
    return None


def surname_stems(*authors):
    stems = []
    for a in authors:
        if not a or norm(a) in ("unknown", "неизвестен", "народ"):
            continue
        for person in re.split(r"\s+(?:и|and|&)\s+|;", a):
            if "," in person:
                person = person.split(",")[0]
            words = [w for w in norm(person).split() if len(w) > 2]
            if words:
                last = words[-1]
                stems.append(last[:-2] if len(last) > 6 else last)  # Russian case endings
    return stems


def author_matches(page, stems):
    if not stems:
        return False
    header = " ".join(v for _, v in HEADER_FIELD.findall(page["text"]))
    scope = header if header.strip() else page["text"][:3000]
    hay = f" {norm(page['final'])} {norm(scope)} "
    return any(f" {s}" in hay for s in stems)


def first_lines(title, quoted_only):
    """The quoted or parenthesised first line that tells apart poems with the same name."""
    pattern = r"[«\"“]([^»\"”]{6,})" if quoted_only else r"\(([^()]{6,})\)|[«\"“]([^»\"”]{6,})"
    out = []
    for m in re.finditer(pattern, title or ""):
        words = norm(next(g for g in m.groups() if g)).split()
        if len(words) >= 2 and not any(c.isdigit() for c in " ".join(words)):
            out.append(" ".join(words[:3]))
    return out


def check_wikisource(rows, books, cache, reject):
    pages_by_row = {}
    for r in rows:
        u = urllib.parse.urlparse(r["url"])
        q = urllib.parse.parse_qs(u.query)
        pages_by_row[id(r)] = (q["lang"][0], q["page"][0].replace("_", " "))
    for lang in sorted({l for l, _ in pages_by_row.values()}):
        fetch_pages(cache, lang, [t for l, t in pages_by_row.values() if l == lang])

    # editions lists: narrow to the first listed edition
    targets = collections.defaultdict(set)
    for lang, title in pages_by_row.values():
        page = cache.data[f"{lang}:{title}"]
        if page_state(page) == "editions_list":
            t = first_edition(page)
            if t:
                targets[lang].add(t)
    for lang, titles in targets.items():
        fetch_pages(cache, lang, titles)

    shared = collections.defaultdict(set)
    for r in rows:
        b = books[r["vid"]]
        shared[pages_by_row[id(r)]].add(norm(b["ru"] or b["en"]))

    kept = []
    for r in rows:
        lang, title = pages_by_row[id(r)]
        book = books[r["vid"]]
        page = cache.data[f"{lang}:{title}"]
        state = page_state(page)
        stems = surname_stems(book["ra"], book["ea"])
        if state == "editions_list":
            # the list itself must be about this author, the edition page often has no header of its own
            list_ok = r["method"] == "wikidata_sitelink" or author_matches(page, stems)
            t = first_edition(page)
            target = cache.data.get(f"{lang}:{t}") if t else None
            if not list_ok or not target or page_state(target) != "ok":
                reject(r, "editions_list_without_text" if list_ok else "other_author")
                continue
            page = target
        elif state != "ok":
            reject(r, state)
            continue
        elif r["method"] != "wikidata_sitelink" and not author_matches(page, stems):
            reject(r, "other_author")
            continue

        quoted_only = len(shared[(lang, title)]) < 2
        lines = first_lines(book["ru"], quoted_only) + first_lines(book["en"], quoted_only)
        hay = norm(page["final"] + " " + page["text"])
        if lines and not any(line in hay for line in lines):
            reject(r, "another_poem_with_same_name")
            continue

        final = page["final"]
        slug = urllib.parse.quote(final.replace(" ", "_"), safe="")
        r["url"] = f"https://ws-export.wmcloud.org/?lang={lang}&format=epub-3&fonts=&page={slug}"
        r["page"] = f"https://{lang}.wikisource.org/wiki/{slug}"
        r["title"] = final
        r["src"] = "wikisource"
        kept.append(r)
    return kept


# --- Internet Archive ---------------------------------------------------------------------------------------------------

def ia_metadata(cache, items):
    todo = [i for i in items if i not in cache.data]

    def get(item):
        url = f"https://archive.org/metadata/{urllib.parse.quote(item)}/metadata"
        for attempt in range(3):
            # curl with a hard deadline: urllib hangs on a response that trickles
            out = subprocess.run(["curl", "-s", "-m", "30", "-A", UA, url], capture_output=True).stdout
            try:
                return item, json.loads(out.decode("utf-8"))["result"]
            except Exception:
                time.sleep(2 * (attempt + 1))
        return item, None

    with cf.ThreadPoolExecutor(6) as ex:
        for n, fu in enumerate(cf.as_completed([ex.submit(get, i) for i in todo]), 1):
            item, meta = fu.result()
            if meta is not None:
                cache.put(item, meta)
            if n % 100 == 0:
                print(f"  archive.org metadata: {n}/{len(todo)}", flush=True)


def ia_year(meta):
    for key in ("date", "year"):
        for v in as_list(meta.get(key)):
            m = re.search(r"(1[4-9]\d\d|20\d\d)", str(v))
            if m:
                return int(m.group(1))
    return None


def ia_verdict(item, meta):
    """None when the item may be published, otherwise the reason."""
    if meta is None:
        return "ia_no_metadata"
    colls = [str(c).lower() for c in as_list(meta.get("collection"))]
    marks = " ".join([item] + [str(x) for k in ("title", "sponsor", "contributor", "source", "scanner")
                               for x in as_list(meta.get(k))]).lower()
    if any(m in marks for m in PIRACY_MARKS):
        return "ia_pirate_source"
    year = ia_year(meta)
    if any(c in ("opensource", "community") or c.startswith(("opensource_", "folkscanomy")) for c in colls):
        return "ia_user_upload_modern_book" if year is None or year > PD_YEAR else "ia_user_upload"
    if year is None or year > PD_YEAR:
        return "ia_published_after_1930_or_undated"
    status = str(meta.get("possible-copyright-status") or "").upper()
    declared = any(s in status for s in ("NOT_IN_COPYRIGHT", "NOT IN COPYRIGHT", "NO KNOWN COPYRIGHT", "PUBLIC DOMAIN"))
    if not (meta.get("scanningcenter") or declared or INSTITUTIONS.intersection(colls)):
        return "ia_not_a_library_scan"
    return None


def ia_items(cache, items):
    """Whole archive.org records (metadata + downloadable files): needed where the file name in the link is only a guess."""
    todo = [i for i in items if i not in cache.data]

    def get(item):
        url = f"https://archive.org/metadata/{urllib.parse.quote(item)}"
        for attempt in range(3):
            out = subprocess.run(["curl", "-s", "-m", "60", "-A", UA, url], capture_output=True).stdout
            try:
                rec = json.loads(out.decode("utf-8"))
                if "error" in rec:
                    raise ValueError(rec["error"])
                files = {f["name"]: int(f.get("size") or 0) or None for f in rec.get("files", [])
                         if not f.get("private") and f.get("name", "").rsplit(".", 1)[-1] in ("epub", "pdf", "txt")}
                return item, {"meta": rec.get("metadata"), "files": files}
            except Exception:
                time.sleep(3 * (attempt + 1))
        return item, None

    with cf.ThreadPoolExecutor(6) as ex:
        for n, fu in enumerate(cf.as_completed([ex.submit(get, i) for i in todo]), 1):
            item, rec = fu.result()
            if rec is not None:
                cache.put(item, rec)
            if n % 200 == 0:
                print(f"  archive.org items: {n}/{len(todo)}", flush=True)


def ia_item_verdict(item, rec, name):
    """For a guessed link: the item must exist, be open to everyone, pass the rights rules and really hold the file."""
    if rec is None:
        return "ia_no_metadata"
    meta = rec["meta"]
    if not meta:
        return "ia_item_missing"
    if str(meta.get("access-restricted-item", "")).lower() == "true":
        return "ia_restricted_lending"
    return ia_verdict(item, meta) or (None if name in rec["files"] else "ia_file_missing")


# --- output -------------------------------------------------------------------------------------------------------------

def write_files_sql(rows, out):
    with open(os.path.join(out, "schema.sql"), "w", encoding="utf-8", newline="\n") as f:
        f.write("""DROP TABLE IF EXISTS book_files_next;
CREATE TABLE book_files_next (
  book INTEGER NOT NULL, n INTEGER NOT NULL, fmt TEXT NOT NULL, lang TEXT NOT NULL, url TEXT NOT NULL,
  page TEXT, src TEXT NOT NULL, lic TEXT NOT NULL, size INTEGER, t TEXT, PRIMARY KEY (book, n)
) WITHOUT ROWID;
""")
    files = []
    for k, start in enumerate(range(0, len(rows), ROWS_PER_FILE), 1):
        name = f"data-{k:03d}.sql"
        files.append(name)
        with open(os.path.join(out, name), "w", encoding="utf-8", newline="\n") as f:
            part = rows[start:start + ROWS_PER_FILE]
            for i in range(0, len(part), ROWS_PER_STATEMENT):
                values = ",\n".join(
                    "(" + ",".join(bs.sql(v) for v in (int(r["vid"]), r["n"], r["fmt"], r["lang"], r["url"], r["page"],
                                                         r["src"], r["lic"], r["size"], r["title"])) + ")"
                    for r in part[i:i + ROWS_PER_STATEMENT])
                f.write(f"INSERT OR REPLACE INTO book_files_next VALUES\n{values};\n")
    books = len({r["vid"] for r in rows})
    with open(os.path.join(out, "swap.sql"), "w", encoding="utf-8", newline="\n") as f:
        f.write("DROP TABLE IF EXISTS book_files;\nALTER TABLE book_files_next RENAME TO book_files;\n")
        f.write(f"INSERT OR REPLACE INTO meta VALUES ('files_links', '{len(rows)}');\n")
        f.write(f"INSERT OR REPLACE INTO meta VALUES ('files_books', '{books}');\n")
        f.write("INSERT OR REPLACE INTO meta VALUES ('files_built', datetime('now'));\n")
    return files


def write_extra_works(master, ids, out):
    """Books that have files but are not in the server catalogue yet: add them the same way build_server_data does."""
    conn = sqlite3.connect(f"file:{master}?mode=ro", uri=True)
    vids = [f"{i:09d}" for i in ids]
    marks = ",".join("?" * len(vids))
    registry = dict(conn.execute(f"SELECT vetro_id, work_id FROM vetro_id_registry WHERE vetro_id IN ({marks})", vids))
    wids = [w for w in registry.values() if w is not None]
    summary = {r[0]: r for r in conn.execute(
        f"SELECT {bi.SUMMARY_COLS} FROM work_bilingual_summary WHERE work_id IN ({','.join('?' * len(wids))})", wids)}
    selected = {v: bi.row_from_summary(summary[w]) for v, w in registry.items() if w in summary}
    details = bs.load_details(conn, set(wids))
    rows = bi.to_rows(selected, {})
    with open(os.path.join(out, "works-extra.sql"), "w", encoding="utf-8", newline="\n") as f:
        for i in range(0, len(rows), 200):
            part = rows[i:i + 200]
            for (bid, ru, en, ra, ea, alt, x, year, flags, cv) in part:
                d = bs.detail_json(dict(details.get(registry[f"{bid:09d}"], {})))
                f.write("INSERT OR IGNORE INTO works (id, ru, en, ra, ea, alt, x, y, f, cv, d) VALUES ("
                        + ",".join(bs.sql(v) for v in (bid, ru, en, ra, ea, alt, x, year, flags, cv, d)) + ");\n")
            listed = ",".join(str(r[0]) for r in part)
            f.write(f"DELETE FROM fts WHERE rowid IN ({listed});\n")
            f.write("INSERT INTO fts(rowid, ru, en, ra, ea, alt, x) SELECT id, ru, en, ra, ea, alt, x FROM works "
                    f"WHERE id IN ({listed});\n")
        f.write("UPDATE meta SET v = (SELECT COUNT(*) FROM works) WHERE k = 'catalog_works';\n")
    return len(rows)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--files", required=True)
    ap.add_argument("--index", required=True, help="vetro_index.sqlite: titles and authors of the books")
    ap.add_argument("--master", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--server-missing", help="JSON {missing:[ids]}: books absent from D1 `works`")
    args = ap.parse_args()
    out = os.path.abspath(args.out)
    os.makedirs(out, exist_ok=True)

    src = sqlite3.connect(f"file:{args.files}?mode=ro", uri=True)
    ix = sqlite3.connect(f"file:{args.index}?mode=ro", uri=True)
    books = {v: {"ru": ru, "en": en, "ra": ra, "ea": ea} for v, ru, en, ra, ea in
             ix.execute("SELECT vetro_id, ru_title, en_title, ru_author, en_author FROM books")}
    pg_titles = dict(src.execute("SELECT gutenberg_id, title FROM gutenberg_catalog"))

    excluded, stats = [], collections.Counter()

    def reject(row, reason):
        excluded.append((row["vid"], books.get(row["vid"], {}).get("ru"), row["source"], row["fmt"], reason, row["landing"]))
        stats[reason] += 1

    rows = []
    for vid, fmt, lang, url, landing, source, source_id, lic, size, method in src.execute(
            "SELECT vetro_id, format, language, download_url, landing_url, source_id, source_book_id, license_id, "
            "file_size_bytes, match_method FROM book_files ORDER BY vetro_id, source_id, format, download_url"):
        lang = LANGS.get((lang or "").lower(), (lang or "unknown").lower())
        rows.append({"vid": vid, "fmt": fmt, "lang": lang, "url": url, "page": landing, "landing": landing, "source": source,
                     "sbid": source_id, "lic": lic, "size": size, "method": method, "title": None, "src": source})
    stats["input_links"] = len(rows)

    for r in [r for r in rows if r["source"].startswith("wikisource") and r["fmt"] == "fb2"]:
        reject(r, "ws_fb2_not_supported")
    rows = [r for r in rows if not (r["source"].startswith("wikisource") and r["fmt"] == "fb2")]
    for r in [r for r in rows if r["vid"] not in books]:
        reject(r, "book_not_in_index")
    rows = [r for r in rows if r["vid"] in books]

    print("== Wikisource", flush=True)
    wiki = [r for r in rows if r["source"].startswith("wikisource")]
    wiki = check_wikisource(wiki, books, Cache(os.path.join(out, "ws_pages.jsonl")), reject)

    print("== Internet Archive", flush=True)
    ia = [r for r in rows if r["source"] == "internet_archive_pd"]
    ia_cache = Cache(os.path.join(out, "ia_meta.jsonl"))
    items = {r["landing"].rsplit("/", 1)[1] for r in ia}
    ia_metadata(ia_cache, sorted(items))
    verdicts = {i: ia_verdict(i, ia_cache.data.get(i)) for i in items}
    kept_ia = []
    for r in ia:
        item = r["landing"].rsplit("/", 1)[1]
        if verdicts[item]:
            reject(r, verdicts[item])
            continue
        meta = ia_cache.data[item]
        r["title"] = str(as_list(meta.get("title"))[0]) if meta.get("title") else None
        r["src"], r["lic"] = "archive", "PD-US"
        kept_ia.append(r)

    # Open Library editions point at archive.org by identifier only: {id}/{id}.{fmt} has to be confirmed item by item.
    print("== Open Library -> Internet Archive", flush=True)
    ol = [r for r in rows if r["source"] == "openlibrary_ia"]
    for r in ol:
        r["item"], r["file"] = (urllib.parse.unquote(p) for p in r["url"].split("/download/", 1)[1].split("/", 1))
    item_cache = Cache(os.path.join(out, "ia_items.jsonl"))
    ia_items(item_cache, sorted({r["item"] for r in ol}))
    for r in ol:
        rec = item_cache.data.get(r["item"])
        reason = ia_item_verdict(r["item"], rec, r["file"])
        if reason:
            reject(r, reason)
            continue
        title = as_list(rec["meta"].get("title"))
        r["title"] = str(title[0]) if title else None
        r["src"], r["lic"], r["size"] = "archive", "PD-US", rec["files"][r["file"]]
        said = str(next(iter(as_list(rec["meta"].get("language"))), "")).strip().lower()
        if r["lang"] == "unknown" and said:  # Open Library often has no language; the scan's record does ("eng", "German")
            said = LANGS.get(said, {"english": "en", "russian": "ru"}.get(said, said))
            r["lang"] = said if len(said) == 2 else "unknown"
        r["page"] = f"https://archive.org/details/{r['item']}"  # where the file comes from, for attribution
        kept_ia.append(r)

    # VETRO-TAIL[book-file-source]: a new library is its own check here (return rows with `src` set) added to `final`.
    rest = [r for r in rows if r["source"] in ("gutenberg", "standardebooks")]
    for r in rest:
        if r["source"] == "gutenberg":
            r["title"] = pg_titles.get(str(r["sbid"]), pg_titles.get(int(r["sbid"]) if str(r["sbid"]).isdigit() else None))

    final, seen, counter = [], set(), collections.Counter()
    for r in sorted(wiki + kept_ia + rest, key=lambda r: (int(r["vid"]), r["src"], r["fmt"], r["url"])):
        key = (r["vid"], r["url"])
        if key in seen:
            continue
        seen.add(key)
        r["n"] = counter[r["vid"]]
        counter[r["vid"]] += 1
        final.append(r)

    write_files_sql(final, out)
    with open(os.path.join(out, "excluded.csv"), "w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["vetro_id", "title", "source", "format", "reason", "page"])
        w.writerows(excluded)
    # Internet Archive items that were not published, one line per item, for the owner to look at
    with open(os.path.join(out, "ia_rejected_items.csv"), "w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["reason", "year", "title", "item_url"])
        for item, reason in sorted(verdicts.items(), key=lambda kv: (str(kv[1]), kv[0])):
            if reason:
                meta = ia_cache.data.get(item) or {}
                w.writerow([reason, ia_year(meta), str(as_list(meta.get("title"))[:1])[2:-2],
                            f"https://archive.org/details/{item}"])
    ids = sorted({int(r["vid"]) for r in final})
    with open(os.path.join(out, "book_ids.json"), "w", encoding="utf-8") as f:
        json.dump(ids, f)

    extra = 0
    if args.server_missing:
        with open(args.server_missing, encoding="utf-8") as f:
            missing = sorted(set(json.load(f)["missing"]) & set(ids))
        extra = write_extra_works(args.master, missing, out)

    report = {"rules": dict(stats), "links": len(final), "books": len(ids), "extra_works": extra,
              "by_source_format": {f"{s}/{f_}": n for (s, f_), n in
                                   sorted(collections.Counter((r["src"], r["fmt"]) for r in final).items())},
              "by_lang": dict(collections.Counter(r["lang"] for r in final).most_common(10))}
    with open(os.path.join(out, "report.json"), "w", encoding="utf-8") as f:
        json.dump(report, f, ensure_ascii=False, indent=2)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
