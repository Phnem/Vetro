"""Adds the fields of build_media_server.extra_fields to the LIVE cards in D1 without rebuilding or swapping tables.

    python -X utf8 cloud\\enrich_cards.py --master <snapshot vetro_media.sqlite> --details <snapshot vetro_media_details.sqlite> --out cloud\\out\\enrich

Writes cards-NN.sql files of UPDATE statements (json_patch: only the new keys are written, the rest of a card stays). Apply each with
`wrangler d1 execute vetro-books --remote --yes --file <file>`. To undo: UPDATE media SET d = json_remove(d, '$.rate', '$.stu', '$.prod',
'$.dirs', '$.cast', '$.net', '$.attr', '$.rel', '$.nat').
"""
import argparse
import json
import os
import sqlite3

from build_media_server import BASE, ID_RE, extra_fields, sql

PER_FILE = 20000


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--master", required=True)
    ap.add_argument("--details", required=True)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    master = sqlite3.connect(f"file:{args.master}?mode=ro", uri=True)
    master.row_factory = sqlite3.Row
    det = sqlite3.connect(f"file:{args.details}?mode=ro", uri=True)
    det.row_factory = sqlite3.Row
    details = {r["vetro_id"]: r for r in det.execute("SELECT * FROM details")}
    lines = []
    for r in master.execute("SELECT vetro_id, media_type, native_title FROM media_master ORDER BY vetro_id"):
        vid = r["vetro_id"]
        if r["media_type"] not in BASE or not ID_RE.match(vid):
            continue
        extra = extra_fields(details.get(vid), r["native_title"])
        if extra:
            blob = json.dumps(extra, ensure_ascii=False, separators=(",", ":"))
            lines.append(f"UPDATE media SET d = json_patch(coalesce(d, '{{}}'), {sql(blob)}) WHERE id = {sql(vid)};\n")
    os.makedirs(args.out, exist_ok=True)
    for i in range(0, len(lines), PER_FILE):
        path = os.path.join(args.out, f"cards-{i // PER_FILE:02d}.sql")
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.writelines(lines[i:i + PER_FILE])
    print(f"titles with new fields: {len(lines)}; files: {(len(lines) + PER_FILE - 1) // PER_FILE}")


if __name__ == "__main__":
    main()
