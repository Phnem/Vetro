"""Cloud catalogue of games: D1 import files for tools/books-api (src/games.js).

    python -X utf8 tools/books-api/scripts/build_games_server.py \
        --master game-dictionary/vetro_games.sqlite --translations game-dictionary/vetro_game_translations.sqlite \
        --out game-dictionary/cloud/out

Both databases are only read. D1 tables (out/server/schema.sql), loaded next to the live ones with --suffix _next and
swapped in by swap.sql:
  games(n, id, ru, en, orig, alt, x, y, st, dev, pl, pop, img, f, cv, d)  n = numeric part of the id, d = JSON detail card
  games_fts = FTS5 over ru, en, orig, alt, x;  games_ext(k, n) = 'steam:292030' -> n

Covers are not copied: `img` is the address at the source (f bit 2 = restricted licence). f bit 1 means the cover is also
in R2 as covers/games/{small|large}/{id}.avif and is set only for keys listed in --uploaded.
"""
import argparse
import json
import os
import re
import sqlite3
import sys
import time

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
sys.path.insert(0, os.path.join(ROOT, "book-dictionary", "v2", "build"))
from common import extra_tokens  # noqa: E402  (same folding / transliteration as the other catalogues)

CHUNK = 15000
FTS_CHUNK = 10000
MAX_ALTS = 10
MAX_ALT_CHARS = 800
MAX_DESC = 1800
EXT_ROWS_PER_STATEMENT = 500
EXT_SOURCES = ("steam", "igdb", "gog")
EXT_VALUE = re.compile(r"^[A-Za-z0-9]{1,16}$")
ID_RE = re.compile(r"^G\d{8}$")
# "S.T.A.L.K.E.R." is split into single letters by the tokenizer, so the joined word goes into the search column too.
ACRONYM = re.compile(r"(?:\w\.){2,}\w?")

# The sources mix languages and spellings; the card carries one canonical name per genre (the app translates it).
GENRES = {
    "Action": ("action", "экшены", "экшен"),
    "Adventure": ("adventure", "приключенческие игры", "приключения"),
    "Arcade": ("arcade", "pinball", "аркады"),
    "Card & Board": ("card & board game", "board game", "board_game", "casino", "quiz", "quiz/trivia", "card game", "настольные"),
    "Casual": ("casual", "казуальные игры"),
    "Fighting": ("fighting", "beat 'em up", "hack and slash/beat 'em up", "файтинги"),
    "Horror": ("horror", "ужасы", "хорроры"),
    "Indie": ("indie", "инди"),
    "Music": ("music", "музыка"),
    "Platformer": ("platform", "platformer", "платформеры"),
    "Point-and-Click": ("point-and-click",),
    "Puzzle": ("puzzle", "головоломки"),
    "Racing": ("racing", "гонки"),
    "RPG": ("role-playing (rpg)", "rpg", "role-playing", "role playing", "ролевые игры"),
    "Sandbox": ("sandbox",),
    "Shooter": ("shooter", "шутеры"),
    "Simulator": ("simulator", "simulation", "симуляторы", "life simulation", "construction and management simulation",
                  "flight simulator", "vehicle simulation"),
    "Sports": ("sport", "sports", "спорт"),
    "Strategy": ("strategy", "стратегии", "turn-based strategy (tbs)", "real time strategy (rts)", "tactical"),
    "Visual Novel": ("visual novel", "визуальные новеллы"),
}
GENRE_OF = {raw: name for name, raws in GENRES.items() for raw in raws}


def sql(v):
    if v is None:
        return "NULL"
    if isinstance(v, (int, float)):
        return str(v)
    return "'" + str(v).replace("'", "''") + "'"


def load_json(text, default):
    try:
        return json.loads(text) if text else default
    except (TypeError, ValueError):
        return default


def clean(value):
    return value.strip() if isinstance(value, str) and value.strip() else None


def strings(text):
    value = load_json(text, [])
    return [v.strip() for v in value if isinstance(v, str) and v.strip()] if isinstance(value, list) else []


def acronyms(*titles):
    return [m.replace(".", "").lower() for t in titles if t for m in ACRONYM.findall(t)]


def genres_of(text):
    return list(dict.fromkeys(GENRE_OF[g.lower()] for g in strings(text) if g.lower() in GENRE_OF))


def card(r, ru_desc, en_desc, cover, ext, platforms):
    d = {}
    desc = ru_desc or en_desc
    if desc:
        d["desc"] = {"t": desc[:MAX_DESC], "l": "ru" if ru_desc else "en"}
    if ru_desc and en_desc:
        d["descEn"] = en_desc[:MAX_DESC]
    gen = genres_of(r["genres_json"])
    if gen:
        d["gen"] = gen
    if platforms:
        d["pl"] = platforms
    for key, col in (("dev", "primary_developer"), ("ser", "series_name"), ("date", "first_release_date")):
        v = clean(r[col])
        if v:
            d[key] = v[:120]
    modes = strings(r["game_modes_json"])[:6]
    if modes:
        d["modes"] = modes
    # Scores are 0..100 at the sources, the catalogue shows 0..10.
    score = r["user_score"] or r["critic_score"]
    if score and score > 0:
        d["rate"] = {"v": round(score / 10, 1), "n": r["user_count"] or 0}
    if r["critic_score"] and r["critic_score"] > 0:
        d["critic"] = round(r["critic_score"])
    if ext:
        d["ext"] = ext
    if cover:
        d["cover"] = cover
    return json.dumps(d, ensure_ascii=False, separators=(",", ":")) if d else None


def read_covers(conn):
    """game id -> (address, source, licence). The one the collector downloaded wins, then the lowest priority number."""
    found = {}
    for vid, url, source, licence in conn.execute(
            "SELECT game_id, url, source, license FROM game_media WHERE media_type = 'cover_vertical' AND url LIKE 'https://%' "
            "ORDER BY game_id, downloaded DESC, priority, id"):
        found.setdefault(vid, (url, source, licence))
    return found


def read_platforms(conn):
    found = {}
    for vid, name in conn.execute(
            "SELECT r.game_id, p.short_name FROM game_platform_releases r JOIN platforms p ON p.id = r.platform_id "
            "ORDER BY r.game_id, p.id"):
        lst = found.setdefault(vid, [])
        if name and name not in lst and len(lst) < 10:
            lst.append(name)
    return found


def read_ext(conn):
    found = {}
    marks = ",".join("?" * len(EXT_SOURCES))
    for vid, source, value in conn.execute(
            f"SELECT game_id, source, external_id FROM game_external_ids WHERE source IN ({marks}) ORDER BY id", EXT_SOURCES):
        value = str(value or "").strip()
        if value.isdigit() and EXT_VALUE.match(value):
            found.setdefault(vid, {}).setdefault(source, int(value))
    return found


def read_translations(path):
    ru, en = {}, {}
    conn = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    for vid, target, summary_ru, summary_en in conn.execute(
            "SELECT vetro_id, target_lang, summary_ru, summary_en FROM game_description_translations WHERE status = 'ok'"):
        if target == "ru" and clean(summary_ru):
            ru[vid] = clean(summary_ru)
        elif target == "en" and clean(summary_en):
            en[vid] = clean(summary_en)
    conn.close()
    return ru, en


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--master", required=True)
    ap.add_argument("--translations", required=True)
    ap.add_argument("--suffix", default="_next")
    ap.add_argument("--out", required=True)
    ap.add_argument("--uploaded", help="file with cover keys already in R2")
    ap.add_argument("--limit", type=int, default=0, help="only the first N games (for checks)")
    args = ap.parse_args()
    uploaded = set()
    if args.uploaded:
        with open(args.uploaded, encoding="utf-8") as fh:
            uploaded = set(fh.read().split())
    t0 = time.time()
    out = os.path.join(os.path.abspath(args.out), "server")
    os.makedirs(out, exist_ok=True)

    conn = sqlite3.connect(f"file:{args.master}?mode=ro", uri=True)
    conn.row_factory = sqlite3.Row
    covers = read_covers(conn)
    platforms = read_platforms(conn)
    ext = read_ext(conn)
    ru_desc, en_desc = read_translations(args.translations)
    print(f"covers {len(covers)}, platforms {len(platforms)}, ids {len(ext)}, ru {len(ru_desc)}, en {len(en_desc)} in {time.time() - t0:.0f}s")

    rows, ext_rows = [], []
    query = "SELECT * FROM games ORDER BY vetro_id" + (f" LIMIT {int(args.limit)}" if args.limit else "")
    for r in conn.execute(query):
        vid = r["vetro_id"]
        if not ID_RE.match(vid):
            continue
        ru, orig = clean(r["localized_ru_title"]), clean(r["original_title"])
        en = clean(r["en_title"]) or clean(r["canonical_title"])
        if not (ru or en or orig):
            continue
        alts = []
        for col in ("alternative_titles_json", "abbreviations_json", "search_aliases_json"):
            alts += [a for a in strings(r[col]) if a not in alts and a not in (ru, en, orig)]
        alt = " | ".join(alts[:MAX_ALTS])[:MAX_ALT_CHARS]
        flags, img, cover = 0, None, None
        if vid in covers:
            img, source, licence = covers[vid]
            cover = {"src": source, "lic": licence}
            flags |= 2  # every game cover is marked as not redistributable by the collector
        if f"covers/games/small/{vid}.avif" in uploaded and f"covers/games/large/{vid}.avif" in uploaded:
            flags |= 1
        own_ext = ext.get(vid)
        own_platforms = platforms.get(vid, [])
        n = int(vid[1:])
        year = r["release_year"]
        status = clean(r["status"])
        rows.append((n, vid, ru, en, orig, alt, " ".join(dict.fromkeys([extra_tokens(ru, en, orig, alt), *acronyms(ru, en, orig)])).strip(), year, None if status == "unknown" else status,
                     clean(r["primary_developer"]), ",".join(own_platforms) or None, round(r["popularity_score"] or 0, 2), img, flags, 0,
                     card(r, ru_desc.get(vid) or clean(r["summary_ru"]), en_desc.get(vid) or clean(r["summary_en"]), cover, own_ext,
                          own_platforms)))
        for name, value in (own_ext or {}).items():
            ext_rows.append((f"{name}:{value}", n))
    print(f"catalogue rows: {len(rows)}; built in {time.time() - t0:.0f}s")

    G, F, E = "games" + args.suffix, "games_fts" + args.suffix, "games_ext" + args.suffix
    with open(os.path.join(out, "schema.sql"), "w", encoding="utf-8", newline="\n") as f:
        f.write(f"""DROP TABLE IF EXISTS {G};
CREATE TABLE {G} (
  n INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, ru TEXT, en TEXT, orig TEXT, alt TEXT, x TEXT, y INTEGER, st TEXT, dev TEXT,
  pl TEXT, pop REAL, img TEXT, f INTEGER NOT NULL DEFAULT 0, cv INTEGER NOT NULL DEFAULT 0, d TEXT
);
DROP TABLE IF EXISTS {E};
CREATE TABLE {E} (k TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (k, n)) WITHOUT ROWID;
CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT);
""")
    for n, start in enumerate(range(0, len(rows), CHUNK), 1):
        with open(os.path.join(out, f"data-{n:03d}.sql"), "w", encoding="utf-8", newline="\n") as f:
            for row in rows[start:start + CHUNK]:
                f.write(f"INSERT OR REPLACE INTO {G} VALUES ({','.join(sql(v) for v in row)});\n")
    for n, start in enumerate(range(0, len(ext_rows), CHUNK * 4), 1):
        with open(os.path.join(out, f"data-ext-{n:03d}.sql"), "w", encoding="utf-8", newline="\n") as f:
            part = ext_rows[start:start + CHUNK * 4]
            for i in range(0, len(part), EXT_ROWS_PER_STATEMENT):
                values = ",".join(f"({sql(k)},{v})" for k, v in part[i:i + EXT_ROWS_PER_STATEMENT])
                f.write(f"INSERT OR IGNORE INTO {E} VALUES {values};\n")
    with open(os.path.join(out, "post-import.sql"), "w", encoding="utf-8", newline="\n") as f:
        f.write(f"DROP TABLE IF EXISTS {F};\n")
        f.write(f"CREATE VIRTUAL TABLE {F} USING fts5(ru, en, orig, alt, x, tokenize='unicode61 remove_diacritics 2', prefix='2 3');\n")
        keys = [r[0] for r in rows]
        for start in range(0, len(keys), FTS_CHUNK):
            lo, hi = keys[start], keys[min(start + FTS_CHUNK, len(keys)) - 1]
            f.write(f"DELETE FROM {F} WHERE rowid BETWEEN {lo} AND {hi};\n")
            f.write(f"INSERT INTO {F}(rowid, ru, en, orig, alt, x) SELECT n, ru, en, orig, alt, x FROM {G} WHERE n BETWEEN {lo} AND {hi};\n")
        f.write(f"INSERT OR REPLACE INTO meta VALUES ('games_titles', '{len(rows)}');\n")
        f.write("INSERT OR REPLACE INTO meta VALUES ('games_built', datetime('now'));\n")
    with open(os.path.join(out, "swap.sql"), "w", encoding="utf-8", newline="\n") as f:
        f.write("DROP TABLE IF EXISTS games_fts;\nDROP TABLE IF EXISTS games;\nDROP TABLE IF EXISTS games_ext;\n")
        f.write(f"ALTER TABLE {G} RENAME TO games;\nALTER TABLE {F} RENAME TO games_fts;\nALTER TABLE {E} RENAME TO games_ext;\n")
    size = sum(os.path.getsize(os.path.join(out, x)) for x in os.listdir(out) if x.startswith("data-"))
    print(f"lookup ids: {len(ext_rows)}; data {size / 1e6:.0f} MB; done in {time.time() - t0:.0f}s -> {out}")


if __name__ == "__main__":
    main()
