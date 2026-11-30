import json, os, time, urllib.request, urllib.error, uuid
os.makedirs("probe", exist_ok=True)
FLUX = "https://black-forest-labs-flux-2-klein-4b.hf.space"
QWEN = "https://linoyts-qwen-image-edit-2511-fast.hf.space"
log = open("probe/report.txt", "w")
def say(*a):
    print(*a, flush=True); print(*a, file=log, flush=True)
def http(url, data=None, headers={}):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, data=data, headers=headers), timeout=240) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
def upload(base, img):
    b = uuid.uuid4().hex
    body = (f'--{b}\r\nContent-Disposition: form-data; name="files"; filename="input0.png"\r\nContent-Type: image/png\r\n\r\n').encode() + img + f"\r\n--{b}--\r\n".encode()
    c, r = http(base + "/gradio_api/upload", body, {"Content-Type": "multipart/form-data; boundary=" + b})
    say("upload", c, r[:200]); return json.loads(r)[0]
def call(name, base, data):
    t = time.time()
    c, r = http(base + "/gradio_api/call/infer", json.dumps({"data": data}).encode(), {"Content-Type": "application/json"})
    say("==", name, "submit", c, r[:300])
    if c != 200: return
    c, r = http(base + "/gradio_api/call/infer/" + json.loads(r)["event_id"])
    say(name, "stream", c, round(time.time() - t), "s", r[-1200:].decode(errors="replace"))
import zlib, struct
def png(n=512):
    rows = b"".join(b"\x00" + b"".join(bytes((220,30,30) if (x-256)**2+(y-256)**2 < 124**2 else (240,170,60)) for x in range(n)) for y in range(n))
    def chunk(t, d): return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
img = png()
open("probe/in.png", "wb").write(img)
def fd(base, **extra):
    p = upload(base, img)
    return dict({"path": p, "orig_name": "input0.png", "mime_type": "image/png", "meta": {"_type": "gradio.FileData"}}, **extra), p
prompt = "Change the red circle to green, keep everything else"
def flux(images): return [prompt, images, "Distilled (4 steps)", 11, False, 1024, 1024, 4, 1.0, False]
def qwen(images): return [images, prompt, 11, False, 1.0, 4, 1024, 1024, False, ]
f, p = fd(FLUX); call("flux app-format", FLUX, flux([{"image": f, "caption": None}]))
f, p = fd(FLUX); call("flux no-caption", FLUX, flux([{"image": f}]))
f, p = fd(FLUX, url=FLUX + "/gradio_api/file=" + "x"); f["url"] = FLUX + "/gradio_api/file=" + p; call("flux with-url", FLUX, flux([{"image": f, "caption": None}]))
call("flux text-only", FLUX, flux(None))
call("flux text-only-empty-list", FLUX, flux([]))
f, p = fd(QWEN); call("qwen app-format", QWEN, qwen([{"image": f, "caption": None}]))
f, p = fd(QWEN); f["url"] = QWEN + "/gradio_api/file=" + p; call("qwen with-url", QWEN, qwen([{"image": f, "caption": None}]))
c, r = http(QWEN + "/config"); j = json.loads(r); say("qwen config", {k: j.get(k) for k in ("version", "show_error", "protocol")})
c, r = http(FLUX + "/config"); j = json.loads(r); say("flux config", {k: j.get(k) for k in ("version", "show_error", "protocol")})

def queue(name, base, data):
    c, r = http(base + "/config"); cfg = json.loads(r)
    idx, dep = next((i, d) for i, d in enumerate(cfg["dependencies"]) if d.get("api_name") == "infer")
    session = uuid.uuid4().hex[:11]
    body = {"data": data, "fn_index": dep.get("id", idx), "session_hash": session, "trigger_id": None, "event_data": None}
    say("== queue", name, "fn", idx, dep.get("id"), "prefix", cfg.get("api_prefix"))
    c, r = http(base + "/gradio_api/queue/join", json.dumps(body).encode(), {"Content-Type": "application/json"})
    say("join", c, r[:300])
    c, r = http(base + "/gradio_api/queue/data?session_hash=" + session)
    say("data", c, r[-1500:].decode(errors="replace"))
queue("flux text", FLUX, flux(None))
f, p = fd(FLUX); queue("flux edit", FLUX, flux([{"image": f, "caption": None}]))
f, p = fd(QWEN); queue("qwen edit", QWEN, qwen([{"image": f, "caption": None}]))
