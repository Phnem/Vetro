"""Собирает языковой пакет переводчика и вносит его в manifest.json.

    python build_pack.py pack_dir out_dir pack_id version lang[:token] [lang[:token] ...]

pack_dir — результат export_marian.py (encoder.onnx, decoder.onnx, tokenizer.json, meta.json); reference.json и прочее
в архив не попадает. В out_dir появляются translate/<pack_id>/<version>.pack и manifest.json (дополняется, если есть).
Токен целевого языка пакета указывают после двоеточия (`pl:>>pol<<`); пусто — модель его не требует.
Загрузка в R2: `wrangler r2 object put vetro-models/<ключ> --file <файл> --remote`.
"""
import hashlib
import json
import os
import sys
import zipfile

FILES = ["encoder.onnx", "decoder.onnx", "tokenizer.json", "meta.json"]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def main():
    pack_dir, out_dir, pack_id, version = sys.argv[1:5]
    languages = {}
    for spec in sys.argv[5:]:
        code, _, token = spec.partition(":")
        languages[code] = {"pack": pack_id, "token": token}
    if not languages:
        sys.exit("укажите хотя бы один язык")

    key = f"translate/{pack_id}/{version}.pack"
    target = os.path.join(out_dir, key)
    os.makedirs(os.path.dirname(target), exist_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for name in FILES:
            z.write(os.path.join(pack_dir, name), name)

    manifest_path = os.path.join(out_dir, "manifest.json")
    manifest = {"schema": 1, "packs": {}, "languages": {}}
    if os.path.isfile(manifest_path):
        with open(manifest_path, encoding="utf-8") as f:
            manifest = json.load(f)
    manifest["packs"][pack_id] = {"url": key, "bytes": os.path.getsize(target), "sha256": sha256(target)}
    manifest["languages"].update(languages)
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=1)
    print(key, manifest["packs"][pack_id])


if __name__ == "__main__":
    main()
