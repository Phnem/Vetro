import json, sys, time
import numpy as np, onnxruntime as ort, torch
from transformers import MarianMTModel, MarianTokenizer
d = sys.argv[1]; name = sys.argv[2]
tok = MarianTokenizer.from_pretrained(name)
hf = MarianMTModel.from_pretrained(name).eval()
meta = json.load(open(f"{d}/meta.json"))
so = ort.SessionOptions(); so.intra_op_num_threads = 4
enc = ort.InferenceSession(f"{d}/encoder.onnx", so, providers=["CPUExecutionProvider"])
dec = ort.InferenceSession(f"{d}/decoder.onnx", so, providers=["CPUExecutionProvider"])
def greedy(text, maxlen=80):
    ids = tok(text, return_tensors="np")["input_ids"].astype(np.int64)
    mask = np.ones_like(ids)
    h = enc.run(None, {"input_ids": ids, "attention_mask": mask})[0]
    out = [meta["decoder_start"]]
    for _ in range(maxlen):
        lg = dec.run(None, {"decoder_ids": np.array([out], dtype=np.int64), "hidden": h, "attention_mask": mask})[0][0]
        lg[meta["pad"]] = -1e9
        n = int(lg.argmax()); out.append(n)
        if n == meta["eos"]: break
    return tok.decode(out[1:], skip_special_tokens=True)
S = ["If you had told me last year that I would be standing here, I would not have believed you.",
     "Well.", "Get out of my way, I have no time for this nonsense!",
     "She said she would come back tomorrow, but I don't think she will.",
     "What are you doing here at this hour?"]
for s in S:
    t = time.time(); o = greedy(s); dt = time.time() - t
    with torch.no_grad():
        r = tok.decode(hf.generate(**tok(s, return_tensors="pt"), num_beams=1, do_sample=False, max_length=80)[0], skip_special_tokens=True)
    print(f"{dt:5.2f}s {'OK ' if o == r else 'DIFF'} | {o}\n         ref| {r}")
