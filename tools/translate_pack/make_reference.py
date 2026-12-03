"""Эталон от HF для проверки Kotlin-токенайзера и декодера.

    python make_reference.py Helsinki-NLP/opus-mt-en-de pack_dir [>>токен<<]

Пишет pack_dir/reference.json: [{"text", "prefix", "ids" (вход модели, с EOS от HF), "out" (жадный перевод int8-модели
пакета), "fp32" (то же у HF, справочно)}]. Пакет (encoder.onnx, decoder.onnx, meta.json) уже должен лежать в pack_dir.
Тест на Kotlin сверяет id один в один, а перевод строка в строку.
"""
import json
import sys

import numpy as np
import onnxruntime as ort
import torch
from transformers import MarianMTModel, MarianTokenizer

SENTENCES = [
    "If you had told me last year that I would be standing here, I would not have believed you.",
    "Well.",
    "Get out of my way, I have no time for this nonsense!",
    "She said she would come back tomorrow, but I don't think she will.",
    "What are you doing here at this hour?",
    "\"Go away,\" he whispered. \"Please.\"",
    "It's 3:45 a.m. and the Hokage's office is empty... again.",
    "I can't believe you'd do this to me, after everything we've been through together!",
    "Senpai, are you really going to fight him alone?",
    "The year 2024 was not kind to us; neither was 2025.",
    "Don't you dare touch her -- she's under my protection.",
    "Mr. Tanaka said, \"You'll regret this.\"",
    "100% sure? No way, that's impossible!",
]


def greedy_onnx(tok, meta, encoder, decoder, ids):
    """Жадное декодирование поставляемых int8-моделей: то же, что делает Kotlin на телефоне."""
    ids = ids.astype(np.int64)
    mask = np.ones_like(ids)
    hidden = encoder.run(None, {"input_ids": ids, "attention_mask": mask})[0]
    out = [meta["decoder_start"]]
    for _ in range(min(meta["max_length"], ids.shape[1] * 2 + 16, 256)):
        logits = decoder.run(None, {"decoder_ids": np.array([out], dtype=np.int64), "hidden": hidden, "attention_mask": mask})[0][0]
        logits[meta["pad"]] = -1e9
        nxt = int(logits.argmax())
        if nxt == meta["eos"]:
            break
        out.append(nxt)
    return tok.decode(out[1:], skip_special_tokens=True)


def main():
    name, out = sys.argv[1], sys.argv[2]
    prefix = (sys.argv[3] + " ") if len(sys.argv) > 3 else ""
    tok = MarianTokenizer.from_pretrained(name)
    model = MarianMTModel.from_pretrained(name).eval()
    meta = json.load(open(f"{out}/meta.json", encoding="utf-8"))
    encoder = ort.InferenceSession(f"{out}/encoder.onnx", providers=["CPUExecutionProvider"])
    decoder = ort.InferenceSession(f"{out}/decoder.onnx", providers=["CPUExecutionProvider"])
    rows = []
    for s in SENTENCES:
        enc = tok(prefix + s, return_tensors="pt")
        with torch.no_grad():
            gen = model.generate(**enc, num_beams=1, do_sample=False, max_length=128)
        rows.append({
            "text": s,
            "prefix": prefix.strip(),
            "ids": enc["input_ids"][0].tolist(),
            # Эталон для Kotlin — int8-модель из пакета; fp32 HF оставлен справочно (квантование местами меняет знак).
            "out": greedy_onnx(tok, meta, encoder, decoder, enc["input_ids"].numpy()),
            "fp32": tok.decode(gen[0], skip_special_tokens=True),
        })
    json.dump(rows, open(f"{out}/reference.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("reference:", len(rows))


if __name__ == "__main__":
    main()
