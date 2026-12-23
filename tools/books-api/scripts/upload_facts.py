"""Facts (media-dictionary/vetro_deep_facts.sqlite) -> D1 `vetro-facts`, served by src/facts.js. Only 'supported' facts go up.

Incremental: a local ledger remembers what is already in the cloud, so a re-run sends the new facts and deletes those that
are no longer 'supported'. It is also resumable: the ledger is written after every file the cloud has accepted.

Usage (from the repository root; needs `npx wrangler login` once):
  python tools/books-api/scripts/upload_facts.py            # upload what is new
  python tools/books-api/scripts/upload_facts.py --dry-run  # only count

The facts database is kept compressed (media-dictionary/vetro_deep_facts.7z): unpack it next to the archive first.
"""
from __future__ import annotations

import argparse
import sqlite3
import subprocess
import sys
import time
from pathlib import Path

API = Path(__file__).resolve().parents[1]
REPO = API.parents[1]
DB_NAME = "vetro-facts"
STATEMENT_BYTES = 80_000  # D1 rejects statements over 100 KB
FACTS_PER_FILE = 50_000
FTS_STEP = 50_000
MAX_REMOVED_SHARE = 0.10  # more than this "gone" means the database is not the one the ledger knows


def q(value) -> str:
    if value is None:
        return "NULL"
    if isinstance(value, (int, float)):
        return repr(value)
    return "'" + str(value).replace("\x00", "").replace("'", "''") + "'"


def inserts(table: str, columns: str, rows) -> list[str]:
    head = f"INSERT OR IGNORE INTO {table} ({columns}) VALUES\n"
    out, part, size = [], [], 0
    for row in rows:
        value = "(" + ",".join(q(v) for v in row) + ")"
        n = len(value.encode("utf-8")) + 2
        if part and size + n > STATEMENT_BYTES:
            out.append(head + ",\n".join(part) + ";\n")
            part, size = [], 0
        part.append(value)
        size += n
    if part:
        out.append(head + ",\n".join(part) + ";\n")
    return out


def wrangler(*args: str) -> None:
    for attempt in range(1, 6):
        r = subprocess.run(["npx.cmd" if sys.platform == "win32" else "npx", "--yes", "wrangler@latest", "d1", "execute",
                            DB_NAME, "--remote", "--yes", *args], cwd=API, capture_output=True, text=True,
                           encoding="utf-8", errors="replace")
        if r.returncode == 0:
            return
        print(f"  wrangler failed (try {attempt}/5): {(r.stdout + r.stderr)[-600:]}", flush=True)
        time.sleep(20 * attempt)
    raise SystemExit("wrangler keeps failing; run the script again to continue from here")


def run_sql(work: Path, name: str, statements: list[str]) -> None:
    path = work / name
    path.write_text("".join(statements), encoding="utf-8", newline="\n")
    wrangler("--file", str(path))
    path.unlink()


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--facts", default=str(REPO / "media-dictionary" / "vetro_deep_facts.sqlite"))
    ap.add_argument("--ledger", default=str(REPO / "media-dictionary" / "facts_uploaded.sqlite"))
    ap.add_argument("--work", default=str(REPO / "media-dictionary" / "cloud" / "out" / "facts"))
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--force", action="store_true", help="allow removing more than 10%% of the uploaded facts")
    args = ap.parse_args()

    if not Path(args.facts).is_file():
        raise SystemExit(f"{args.facts} not found (unpack vetro_deep_facts.7z first)")
    work = Path(args.work)
    work.mkdir(parents=True, exist_ok=True)

    db = sqlite3.connect(Path(args.ledger).resolve().as_uri(), uri=True)
    db.executescript("CREATE TABLE IF NOT EXISTS done (fact_id TEXT PRIMARY KEY, n INTEGER NOT NULL);"
                     "CREATE TABLE IF NOT EXISTS src (url TEXT PRIMARY KEY, s INTEGER NOT NULL);"
                     "CREATE TABLE IF NOT EXISTS state (k TEXT PRIMARY KEY, v INTEGER NOT NULL);")
    db.execute("ATTACH DATABASE ? AS f", (Path(args.facts).resolve().as_uri() + "?mode=ro",))
    state = dict(db.execute("SELECT k, v FROM state"))

    def remember(key: str, value: int) -> None:
        state[key] = value
        db.execute("INSERT OR REPLACE INTO state VALUES (?, ?)", (key, value))

    db.execute("CREATE TEMP TABLE now_supported AS SELECT fact_id FROM f.work_facts WHERE verification_status='supported'")
    db.execute("CREATE INDEX temp.now_supported_id ON now_supported(fact_id)")
    removed = db.execute("SELECT fact_id, n FROM done WHERE fact_id NOT IN (SELECT fact_id FROM now_supported)").fetchall()
    fresh = db.execute("SELECT COUNT(*) FROM now_supported WHERE fact_id NOT IN (SELECT fact_id FROM done)").fetchone()[0]
    uploaded = db.execute("SELECT COUNT(*) FROM done").fetchone()[0]
    print(f"in the cloud: {uploaded}, new: {fresh}, to remove: {len(removed)}", flush=True)
    if uploaded and len(removed) > uploaded * MAX_REMOVED_SHARE and not args.force:
        raise SystemExit("too many facts disappeared - wrong or empty database? (--force to delete them anyway)")
    if args.dry_run:
        return

    for name in ("facts.sql", "facts_triggers.sql")[: 2 if state.get("triggers") else 1]:
        wrangler("--file", str(API / "schema" / name))

    # ordered by work, so one work's facts sit together; fact_id keeps the order stable between runs
    pending = db.execute(
        "SELECT w.fact_id, w.vetro_id, w.category, w.fact_type, w.entity_name, w.description, w.language, w.part_ref, "
        "w.source_url, w.source_kind, w.confidence_score FROM f.work_facts w "
        "WHERE w.verification_status='supported' AND w.fact_id NOT IN (SELECT fact_id FROM done) "
        "ORDER BY w.vetro_id, w.category, w.fact_id").fetchall()
    n = state.get("next_n", 1)
    s = db.execute("SELECT COALESCE(MAX(s), 0) FROM src").fetchone()[0]
    known = dict(db.execute("SELECT url, s FROM src"))
    for start in range(0, len(pending), FACTS_PER_FILE):
        part = pending[start:start + FACTS_PER_FILE]
        new_sources, facts, done = [], [], []
        for fact_id, vid, cat, kind, name, text, lang, part_ref, url, source_kind, conf in part:
            sid = None
            if url:
                sid = known.get(url)
                if sid is None:
                    s += 1
                    sid = known[url] = s
                    new_sources.append((sid, url, source_kind))
            facts.append((n, vid, cat, kind, name, text or "", lang, part_ref, sid, conf))
            done.append((fact_id, n))
            n += 1
        run_sql(work, "facts.sql", inserts("sources", "s,url,kind", new_sources)
                + inserts("facts", "n,id,cat,type,name,text,lang,part,s,conf", facts))
        db.executemany("INSERT OR REPLACE INTO done VALUES (?, ?)", done)
        db.executemany("INSERT OR REPLACE INTO src VALUES (?, ?)", [(url, sid) for sid, url, _ in new_sources])
        remember("next_n", n)
        db.commit()
        print(f"facts {min(start + FACTS_PER_FILE, len(pending))}/{len(pending)}", flush=True)

    if not state.get("triggers"):
        # first load: fill the search index in slices, then let the triggers keep it in step
        fold = "replace(replace({0}, 'ё', 'е'), 'Ё', 'Е')"
        last = n - 1
        lo = state.get("fts_upto", 0) + 1
        while lo <= last:
            hi = min(lo + FTS_STEP - 1, last)
            run_sql(work, "fts.sql", [f"INSERT INTO facts_fts(rowid, name, text) SELECT n, {fold.format('name')}, "
                                      f"{fold.format('text')} FROM facts WHERE n BETWEEN {lo} AND {hi};\n"])
            remember("fts_upto", hi)
            db.commit()
            print(f"search index {hi}/{last}", flush=True)
            lo = hi + 1
        wrangler("--file", str(API / "schema" / "facts_triggers.sql"))
        remember("triggers", 1)
        db.commit()

    for start in range(0, len(removed), 5000):
        part = removed[start:start + 5000]
        run_sql(work, "delete.sql", [f"DELETE FROM facts WHERE n IN ({','.join(str(x) for _, x in part)});\n"])
        db.executemany("DELETE FROM done WHERE fact_id = ?", [(fact_id,) for fact_id, _ in part])
        db.commit()
        print(f"removed {min(start + 5000, len(removed))}/{len(removed)}", flush=True)

    total = db.execute("SELECT COUNT(*) FROM done").fetchone()[0]
    print(f"done: {total} facts in the cloud")


if __name__ == "__main__":
    main()
