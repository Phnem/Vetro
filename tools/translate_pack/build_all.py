"""Собирает и выгружает в R2 пакеты переводчика для всех языков приложения (Opus-MT en→xx, см. INVENTORY.md).

    python build_all.py work_dir [--only id,id] [--no-upload]

Для каждого пакета: export_marian.py → проверка перевода (пустой вывод и зацикливание считаются сбоем) →
build_pack.py (архив + запись в manifest.json) → `wrangler r2 object put`. Уже собранные и выгруженные пакеты
пропускаются, поэтому скрипт можно перезапускать после сбоя. В конце manifest.json выгружается в R2.
Результат: work_dir/cdn/{manifest.json, translate/<id>/1.pack}, work_dir/build.log.
"""
import argparse
import json
import os
import shutil
import subprocess
import sys

import numpy as np
import onnxruntime as ort
from transformers import MarianTokenizer

HERE = os.path.dirname(os.path.abspath(__file__))
CDN_PROJECT = os.path.join(os.path.dirname(HERE), "models-cdn")
BUCKET = "vetro-models"
VERSION = "1"

# Классические модели en→xx: по одной на язык. Токен нужен там, где в словаре есть языковые метки.
DEDICATED = {
    **{c: "" for c in "sq af cy hu ht gl el da he id ga is es it ca mk mt mr de nl ro ru sk sw tl uk ur fi fr hi cs sv eo et".split()},
    "ar": ">>ara<<", "bg": ">>bul<<", "vi": ">>vie<<", "zh": ">>cmn_Hans<<", "ja": "",
}
MODEL_OF = {"ja": "Helsinki-NLP/opus-mt-en-jap"}

# (id пакета, модель, [(язык, токен)]) — одна модель обслуживает несколько языков.
GROUPS = [
    ("en-ko", "Helsinki-NLP/opus-mt-tc-big-en-ko", [("ko", "")]),
    ("en-lv", "Helsinki-NLP/opus-mt-tc-big-en-lv", [("lv", ">>lav<<")]),
    ("en-lt", "Helsinki-NLP/opus-mt-tc-big-en-lt", [("lt", "")]),
    ("en-tr", "Helsinki-NLP/opus-mt-tc-big-en-tr", [("tr", "")]),
    ("en-pt", "Helsinki-NLP/opus-mt-tc-big-en-pt", [("pt", ">>por<<")]),
    ("en-gmq", "Helsinki-NLP/opus-mt-tc-big-en-gmq", [("no", ">>nob<<")]),
    ("en-sh", "Helsinki-NLP/opus-mt-tc-base-en-sh", [("hr", ">>hrv<<")]),
    ("en-sla", "Helsinki-NLP/opus-mt-tc-bible-big-deu_eng_fra_por_spa-sla", [("pl", ">>pol<<"), ("sl", ">>slv<<"), ("be", ">>bel<<")]),
    ("en-inc", "Helsinki-NLP/opus-mt-tc-bible-big-deu_eng_fra_por_spa-inc", [("bn", ">>ben<<"), ("gu", ">>guj<<")]),
    ("en-iir", "Helsinki-NLP/opus-mt-tc-bible-big-deu_eng_fra_por_spa-iir", [("fa", ">>pes<<")]),
    ("en-dra", "Helsinki-NLP/opus-mt-en-dra", [("kn", ">>kan<<"), ("ta", ">>tam<<"), ("te", ">>tel<<")]),
    ("en-mul", "Helsinki-NLP/opus-mt-tc-bible-big-deu_eng_fra_por_spa-mul", [("ms", ">>msa_Latn<<"), ("th", ">>tha<<")]),  # >>zsm_Latn<< даёт испанский текст; ka — бессмыслица, не выдаём
]

SAMPLES = [
    "I told you not to come here.",
    "Senpai, are you really going to fight him alone?",
    "If you had told me last year that I would be standing here, I would not have believed you.",
]


def plan():
    out = [(f"en-{c}", MODEL_OF.get(c, f"Helsinki-NLP/opus-mt-en-{c}"), [(c, t)]) for c, t in DEDICATED.items()]
    return out + GROUPS


def run_export(model, out):
    # Зависшая загрузка весов (так вис en-is) не должна останавливать остальные пакеты: через 25 минут — сбой.
    subprocess.run([sys.executable, os.path.join(HERE, "export_marian.py"), model, out], check=True, timeout=25 * 60)


def greedy(tok, meta, enc, dec, text):
    ids = tok(text, return_tensors="np")["input_ids"].astype(np.int64)
    mask = np.ones_like(ids)
    hidden = enc.run(None, {"input_ids": ids, "attention_mask": mask})[0]
    out = [meta["decoder_start"]]
    for _ in range(min(meta["max_length"], ids.shape[1] * 2 + 16, 256)):
        logits = dec.run(None, {"decoder_ids": np.array([out], dtype=np.int64), "hidden": hidden, "attention_mask": mask})[0][0]
        logits[meta["pad"]] = -1e9
        nxt = int(logits.argmax())
        if nxt == meta["eos"]:
            break
        out.append(nxt)
    return tok.decode(out[1:], skip_special_tokens=True), out[1:]


def check(model, src, langs, log):
    """Переводит три фразы на каждый язык пакета; пустой или зациклившийся вывод — сбой."""
    tok = MarianTokenizer.from_pretrained(model)
    meta = json.load(open(os.path.join(src, "meta.json"), encoding="utf-8"))
    opts = ort.SessionOptions()
    enc = ort.InferenceSession(os.path.join(src, "encoder.onnx"), opts, providers=["CPUExecutionProvider"])
    dec = ort.InferenceSession(os.path.join(src, "decoder.onnx"), opts, providers=["CPUExecutionProvider"])
    vocab = tok.get_vocab()
    good = []
    for lang, token in langs:
        if token and token not in vocab:
            log(f"  ! {lang}: токена {token} нет в словаре — язык пропущен")
            continue
        bad = False
        for s in SAMPLES:
            text, ids = greedy(tok, meta, enc, dec, f"{token} {s}".strip())
            tail = ids[-6:]
            runaway = len(ids) >= 6 and len(set(tail)) == 1
            log(f"  {lang}: {text!r}")
            bad = bad or not text.strip() or runaway
        if bad:
            log(f"  ! {lang}: пустой или зациклившийся перевод — язык пропущен")
        else:
            good.append((lang, token))
    return good


def wrangler_put(key, path, content_type):
    npx = shutil.which("npx") or shutil.which("npx.cmd")
    subprocess.run(
        [npx, "wrangler", "r2", "object", "put", f"{BUCKET}/{key}", "--file", path, "--content-type", content_type, "--remote"],
        cwd=CDN_PROJECT, check=True,
    )


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("work")
    ap.add_argument("--only", default="")
    ap.add_argument("--no-upload", action="store_true")
    args = ap.parse_args()
    cdn = os.path.join(args.work, "cdn")
    os.makedirs(cdn, exist_ok=True)
    logfile = open(os.path.join(args.work, "build.log"), "a", encoding="utf-8")

    def log(msg):
        print(msg, flush=True)
        logfile.write(msg + "\n")
        logfile.flush()

    only = set(filter(None, args.only.split(",")))
    failed = []
    for pack_id, model, langs in plan():
        if only and pack_id not in only:
            continue
        key = f"translate/{pack_id}/{VERSION}.pack"
        archive = os.path.join(cdn, key)
        marker = archive + ".uploaded"
        if os.path.isfile(marker):
            log(f"= {pack_id}: уже выгружен")
            continue
        try:
            if not os.path.isfile(archive):
                log(f"> {pack_id} <- {model}")
                src = os.path.join(args.work, "src", pack_id)
                shutil.rmtree(src, ignore_errors=True)
                run_export(model, src)
                good = check(model, src, langs, log)
                if not good:
                    raise RuntimeError("ни один язык пакета не прошёл проверку")
                spec = [f"{lang}:{token}" for lang, token in good]
                subprocess.run([sys.executable, os.path.join(HERE, "build_pack.py"), src, cdn, pack_id, VERSION, *spec], check=True)
                shutil.rmtree(src, ignore_errors=True)
            if not args.no_upload:
                wrangler_put(key, archive, "application/zip")
                open(marker, "w").close()
                log(f"+ {pack_id}: выгружен")
        except Exception as e:  # один сбойный пакет не должен останавливать остальные
            log(f"x {pack_id}: {e}")
            failed.append(pack_id)

    if not args.no_upload and os.path.isfile(os.path.join(cdn, "manifest.json")):
        wrangler_put("manifest.json", os.path.join(cdn, "manifest.json"), "application/json")
        log("manifest.json выгружен")
    log("сбои: " + (", ".join(failed) if failed else "нет"))


if __name__ == "__main__":
    main()
