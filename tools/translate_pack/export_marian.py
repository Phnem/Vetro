"""Marian / Opus-MT -> ONNX int8 + токенайзер для телефона.

    python export_marian.py Helsinki-NLP/opus-mt-en-de out_dir [--no-quant]

Что получается в out_dir:
  encoder.onnx   input_ids[1,S], attention_mask[1,S] -> hidden[1,S,D]
  decoder.onnx   decoder_ids[1,T], hidden[1,S,D], attention_mask[1,S] -> logits[1,V] (последняя позиция)
  tokenizer.json пары (кусок, оценка) исходного и целевого SentencePiece + словарь куски -> id
  meta.json      id служебных токенов, размеры, длина, версия формата

Без кэша ключей и значений: декодер пересчитывает префикс на каждом шаге. Для субтитров (до ~60 токенов)
это терпимо; кэш добавим после замера. Всё считается на телефоне, R2 только хранит готовые файлы.
"""
import argparse
import json
import os
import sys

import torch
from transformers import MarianMTModel, MarianTokenizer

FORMAT_VERSION = 1


class Encoder(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.encoder = model.get_encoder()

    def forward(self, input_ids, attention_mask):
        return self.encoder(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state


class Decoder(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.decoder = model.get_decoder()
        self.lm_head = model.lm_head
        self.register_buffer("bias", model.final_logits_bias.clone())

    def forward(self, decoder_ids, hidden, attention_mask):
        out = self.decoder(
            input_ids=decoder_ids,
            encoder_hidden_states=hidden,
            encoder_attention_mask=attention_mask,
            use_cache=False,
        ).last_hidden_state
        return self.lm_head(out[:, -1, :]) + self.bias


def pieces(proc):
    """Обычные куски SentencePiece с оценками; служебные (<unk>, <s>, </s>) в разбиение не входят."""
    return [
        [proc.id_to_piece(i), proc.get_score(i)]
        for i in range(proc.get_piece_size())
        if not (proc.is_control(i) or proc.is_unknown(i) or proc.is_byte(i))
    ]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("model")
    ap.add_argument("out")
    ap.add_argument("--no-quant", action="store_true")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    tok = MarianTokenizer.from_pretrained(args.model)
    model = MarianMTModel.from_pretrained(args.model).eval()
    cfg = model.config

    s = 7
    ids = torch.randint(3, 100, (1, s))
    mask = torch.ones(1, s, dtype=torch.long)
    enc = Encoder(model).eval()
    enc_path = os.path.join(args.out, "encoder.fp32.onnx")
    torch.onnx.export(
        enc, (ids, mask), enc_path, input_names=["input_ids", "attention_mask"], output_names=["hidden"],
        dynamic_axes={"input_ids": {1: "S"}, "attention_mask": {1: "S"}, "hidden": {1: "S"}},
        opset_version=17, dynamo=False,
    )
    hidden = enc(ids, mask).detach()
    dec = Decoder(model).eval()
    dec_ids = torch.tensor([[cfg.decoder_start_token_id, 5, 6]])
    dec_path = os.path.join(args.out, "decoder.fp32.onnx")
    torch.onnx.export(
        dec, (dec_ids, hidden, mask), dec_path, input_names=["decoder_ids", "hidden", "attention_mask"], output_names=["logits"],
        dynamic_axes={"decoder_ids": {1: "T"}, "hidden": {1: "S"}, "attention_mask": {1: "S"}},
        opset_version=17, dynamo=False,
    )

    final = {}
    for name in ("encoder", "decoder"):
        src = os.path.join(args.out, f"{name}.fp32.onnx")
        dst = os.path.join(args.out, f"{name}.onnx")
        if args.no_quant:
            os.replace(src, dst)
        else:
            from onnxruntime.quantization import QuantType, quantize_dynamic

            quantize_dynamic(src, dst, weight_type=QuantType.QInt8)
            os.remove(src)
        final[name] = os.path.getsize(dst)

    json.dump(
        {"source": pieces(tok.spm_source), "target": pieces(tok.spm_target), "vocab": tok.get_vocab()},
        open(os.path.join(args.out, "tokenizer.json"), "w", encoding="utf-8"),
        ensure_ascii=False,
    )
    json.dump(
        {
            "format": FORMAT_VERSION,
            "model": args.model,
            "d_model": cfg.d_model,
            "vocab_size": cfg.vocab_size,
            "pad": cfg.pad_token_id,
            "eos": cfg.eos_token_id,
            "unk": tok.unk_token_id,
            "decoder_start": cfg.decoder_start_token_id,
            # У bible-моделей max_length в конфиге пуст (None): телефону нужно число, декодер всё равно режет по длине фразы.
            "max_length": cfg.max_length or 512,
            "bytes": final,
        },
        open(os.path.join(args.out, "meta.json"), "w", encoding="utf-8"),
        ensure_ascii=False,
        indent=1,
    )
    print("OK", final)


if __name__ == "__main__":
    sys.exit(main())
