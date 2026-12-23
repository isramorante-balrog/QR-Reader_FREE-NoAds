"""Genera las imágenes de app/src/androidTest/assets/codes.

Uso: pip install zxing-cpp segno pillow && python tools/make_test_codes.py
"""
import io
import json
import random
from pathlib import Path

import segno
import zxingcpp
from PIL import Image, ImageDraw, ImageFilter, ImageOps

OUT = Path(__file__).parent.parent / "app/src/androidTest/assets/codes"
URL = "https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds"
expected = {}


def qr(text, scale=10, border=4, **kw):
    data = io.BytesIO()
    segno.make(text, **kw).save(data, kind="png", scale=scale, border=border)
    return Image.open(data).convert("L")


def bars(text, fmt, scale=4):
    code = zxingcpp.create_barcode(text, fmt)
    return Image.fromarray(zxingcpp.write_barcode_to_image(code, scale=scale, add_quiet_zones=True)).convert("L")


def save(name, image, *texts):
    image.save(OUT / f"{name}.png")
    expected[name] = list(texts)


OUT.mkdir(parents=True, exist_ok=True)
for old in OUT.glob("*.png"):
    old.unlink()

plain = qr(URL)
save("simple", plain, URL)
save("inverted", ImageOps.invert(plain), URL)
save("rotated", plain.rotate(33, expand=True, fillcolor=255, resample=Image.BICUBIC), URL)
save("upside_down", plain.rotate(180), URL)
save("mirrored", ImageOps.mirror(plain), URL)
save("no_margin", qr(URL, border=0), URL)
save("no_margin_dark", ImageOps.expand(qr(URL, border=1), 60, 40), URL)
save("tiny", qr(URL, scale=2), URL)
save("blurred", plain.filter(ImageFilter.GaussianBlur(4)), URL)
save("low_contrast", plain.point(lambda v: 120 + v * 40 // 255), URL)

w, h = plain.size
save("perspective", plain.transform(
    (w, h), Image.Transform.QUAD, (-60, -40, -10, h + 30, w + 90, h + 80, w + 10, -20), Image.BICUBIC, fillcolor=255), URL)

random.seed(1)
noisy = plain.copy()
px = noisy.load()
for _ in range(w * h // 12):
    px[random.randrange(w), random.randrange(h)] = random.randrange(256)
save("noisy", noisy, URL)

covered = qr(URL, error="h", boost_error=False)
cw, ch = covered.size
ImageDraw.Draw(covered).ellipse((cw * .39, ch * .39, cw * .61, ch * .61), fill=200)
save("logo_in_center", covered, URL)

mask = ImageOps.invert(plain)
transparent = Image.new("RGBA", plain.size, (0, 0, 0, 0))
transparent.putalpha(mask)
save("transparent", transparent, URL)

photo = Image.new("L", (3000, 4000), 150)
photo.paste(qr(URL, scale=6).rotate(8, expand=True, fillcolor=255), (1800, 2600))
save("small_in_big_photo", photo, URL)

long = "Fuerza " * 300
save("dense", qr(long, scale=5, error="l"), long)
accents = "Más peso, carnal: ñ á ü ¿? 💀🔌 日本語"
save("unicode", qr(accents, encoding="utf-8"), accents)
wifi = "WIFI:T:WPA;S:Gym Balrog;P:pesado123;;"
save("wifi", qr(wifi), wifi)

F = zxingcpp.BarcodeFormat
save("ean13", bars("7501031311309", F.EAN13), "7501031311309")
save("ean13_sideways", bars("7501031311309", F.EAN13).rotate(90, expand=True), "7501031311309")
# Un UPC-A es un EAN-13 que empieza con 0.
save("upc_a", bars("036000291452", F.UPCA), "0036000291452")
save("code128", bars("GUIA-123456", F.Code128), "GUIA-123456")
save("code39", bars("ABC-123", F.Code39), "ABC-123")
save("itf", bars("12345678901231", F.ITF), "12345678901231")
save("data_matrix", bars("Data Matrix 123", F.DataMatrix, 8), "Data Matrix 123")
save("aztec", bars("M1BALROG/LIFTS", F.Aztec, 8), "M1BALROG/LIFTS")
save("pdf417", bars("PDF417 de prueba", F.PDF417), "PDF417 de prueba")

micro = io.BytesIO()
segno.make_micro("12345").save(micro, kind="png", scale=10)
save("micro_qr", Image.open(micro).convert("L"), "12345")

two = Image.new("L", (w * 2, h), 255)
two.paste(plain, (0, 0))
two.paste(qr("segundo").resize((w, h)), (w, 0))
save("two_codes", two, URL, "segundo")
save("nothing", Image.effect_noise((800, 800), 60))

# Lo que "ve" la cámara del emulador en tools/camera_test.sh.
scene = Image.effect_noise((1920, 1440), 25).point(lambda v: v * 3 // 4)
# Repetido porque cada versión del emulador recorta la imagen por un lado distinto.
code = qr(URL, scale=5).rotate(7, expand=True, fillcolor=120, resample=Image.BICUBIC)
for x in range(40, 1920 - code.width, code.width + 60):
    for y in range(40, 1440 - code.height, code.height + 60):
        scene.paste(code, (x, y))
scene.filter(ImageFilter.GaussianBlur(1)).convert("RGB").save(Path(__file__).parent / "camera_scene.jpg", quality=90)

(OUT / "expected.json").write_text(json.dumps(expected, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
print(len(expected), "imágenes")
