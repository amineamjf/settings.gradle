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
    body = (f'--{b}\r\nContent-Disposition: form-data; name="files"; filename="input0.jpg"\r\nContent-Type: image/jpeg\r\n\r\n').encode() + img + f"\r\n--{b}--\r\n".encode()
    c, r = http(base + "/gradio_api/upload", body, {"Content-Type": "multipart/form-data; boundary=" + b})
    say("upload", c, r[:200]); return json.loads(r)[0]
def call(name, base, data):
    t = time.time()
    c, r = http(base + "/gradio_api/call/infer", json.dumps({"data": data}).encode(), {"Content-Type": "application/json"})
    say("==", name, "submit", c, r[:300])
    if c != 200: return
    c, r = http(base + "/gradio_api/call/infer/" + json.loads(r)["event_id"])
    say(name, "stream", c, round(time.time() - t), "s", r[-1200:].decode(errors="replace"))
# A real JPEG made with ImageMagick on the runner
os.system("convert -size 512x512 gradient:orange-blue -fill red -draw 'circle 256,256 256,380' -quality 92 probe/in.jpg")
img = open("probe/in.jpg", "rb").read()
def fd(base, **extra):
    p = upload(base, img)
    return dict({"path": p, "orig_name": "input0.jpg", "mime_type": "image/jpeg", "meta": {"_type": "gradio.FileData"}}, **extra), p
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
