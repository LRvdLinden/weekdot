#!/usr/bin/env python3
"""Draws the Weekdot app icons (iOS-style calendar: abbreviated weekday above the date),
the launch logo and website images.  Run from the repo root:  python3 tools/make_icons.py
"""
import json, os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_DIR = "/usr/share/fonts/opentype/inter"
S = 4

RED = (232, 53, 47)          # #E8352F, brand colour
BLACK = (17, 17, 17)
PURPLE = RED
PURPLE_DEEP = (91, 33, 182)  # #5B21B6
LILAC = (237, 233, 254)      # #EDE9FE
INK = (24, 24, 32)
WHITE = (255, 255, 255)
DARK_BG = (24, 20, 38)
INDIGO = PURPLE
INK = (24, 24, 32)

# Default icon + alternates (name, weekday label, dark?)
ICONS = [
    ("AppIcon", "MON", "white"),        # white tile (default)
    ("AppIcon-Black", "MON", "black"),  # black tile
]


def font(name, px):
    return ImageFont.truetype(os.path.join(FONT_DIR, name), px)


def draw_face(img, box, label=None, style="white", number=None):
    """Weekdot icon: white (or black) tile, red header band with two ring holes, and the name
    'Weekdot' in bold below. label/number are ignored (kept for old callers)."""
    d = ImageDraw.Draw(img)
    x0, y0, x1, y1 = box
    w = x1 - x0
    k = w / 1024.0

    def P(x, y):
        return (x0 + x * k, y0 + y * k)

    tinted_mode = style == "tinted"
    band = WHITE if tinted_mode else RED
    text = WHITE if style in ("black", "tinted") else RED
    tile = (0, 0, 0) if tinted_mode else bg_for(style)
    # header band across the top of the tile
    d.rectangle([P(0, 0), P(1024, 318)], fill=band)
    # seven little day dots (one per weekday)
    dot = tile if tinted_mode else (WHITE if style != "black" else BLACK)
    for i in range(7):
        cx = 272 + i * 80
        d.ellipse([P(cx - 21, 159 - 21), P(cx + 21, 159 + 21)], fill=dot)
    # wordmark
    word = "Weekdot"
    size = int(w * 0.285)
    f = font("Inter-ExtraBold.otf", size)
    while d.textlength(word, font=f) > w * 0.80 and size > 10:
        size -= max(1, size // 50)
        f = font("Inter-ExtraBold.otf", size)
    bb = d.textbbox((0, 0), word, font=f)
    tw, th = bb[2] - bb[0], bb[3] - bb[1]
    d.text((x0 + (w - tw) / 2 - bb[0], y0 + 318 * k + (706 * k - th) / 2 - bb[1] - 10 * k), word, font=f, fill=text)


def bg_for(style):
    return {"black": BLACK}.get(style, WHITE)


def icon_full(label, style="white", size=1024):
    img = Image.new("RGBA", (1024 * S, 1024 * S), bg_for(style) + (255,))
    draw_face(img, (0, 0, 1024 * S, 1024 * S), label, style)
    return img.resize((size, size), Image.LANCZOS)


def icon_mac(label, style="white", size=1024):
    big = Image.new("RGBA", (1024 * S, 1024 * S), (0, 0, 0, 0))
    sh = Image.new("RGBA", big.size, (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle([100 * S, 114 * S, 924 * S, 938 * S], radius=185 * S, fill=(0, 0, 0, 80))
    big.alpha_composite(sh.filter(ImageFilter.GaussianBlur(14 * S)))
    face = Image.new("RGBA", (824 * S, 824 * S), bg_for(style) + (255,))
    draw_face(face, (0, 0, 824 * S, 824 * S), label, style)
    m = Image.new("L", face.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, 824 * S - 1, 824 * S - 1], radius=185 * S, fill=255)
    face.putalpha(m)
    big.alpha_composite(face, (100 * S, 100 * S))
    return big.resize((size, size), Image.LANCZOS)


def rounded(im, r=0.225):
    im = im.copy().convert("RGBA")
    m = Image.new("L", im.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, im.size[0] - 1, im.size[1] - 1], radius=int(im.size[0] * r), fill=255)
    im.putalpha(m)
    return im


def write_contents(path, data):
    with open(os.path.join(path, "Contents.json"), "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def ensure(p):
    os.makedirs(p, exist_ok=True)
    return p


INFO = {"author": "xcode", "version": 1}


def tinted(label=None):
    """Grayscale version for the iOS 18 'tinted' home screen (the system adds the tint)."""
    img = Image.new("RGBA", (1024 * S, 1024 * S), (0, 0, 0, 255))
    draw_face(img, (0, 0, 1024 * S, 1024 * S), style="tinted")
    return img.resize((1024, 1024), Image.LANCZOS)


def main():
    # One app icon that follows light / dark / tinted mode (iOS 18+; older iOS uses the light one).
    path = ensure(os.path.join(ROOT, "Weekdot", "Assets.xcassets", "AppIcon.appiconset"))
    light, dark = icon_full("MON", "white"), icon_full("MON", "black")
    light.convert("RGB").save(os.path.join(path, "icon-light-1024.png"))
    dark.convert("RGB").save(os.path.join(path, "icon-dark-1024.png"))
    tinted("MON").convert("RGB").save(os.path.join(path, "icon-tinted-1024.png"))
    images = [
        {"filename": "icon-light-1024.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"},
        {"appearances": [{"appearance": "luminosity", "value": "dark"}], "filename": "icon-dark-1024.png",
         "idiom": "universal", "platform": "ios", "size": "1024x1024"},
        {"appearances": [{"appearance": "luminosity", "value": "tinted"}], "filename": "icon-tinted-1024.png",
         "idiom": "universal", "platform": "ios", "size": "1024x1024"},
    ]
    mac = icon_mac("MON", "white")
    for pt in (16, 32, 128, 256, 512):
        for scale in (1, 2):
            px = pt * scale
            mfn = f"icon-mac-{pt}@{scale}x.png"
            mac.resize((px, px), Image.LANCZOS).save(os.path.join(path, mfn))
            images.append({"filename": mfn, "idiom": "mac", "scale": f"{scale}x", "size": f"{pt}x{pt}"})
    write_contents(path, {"images": images, "info": INFO})

    default = icon_full("MON")
    wicon = ensure(os.path.join(ROOT, "WeekdotWatch", "Assets.xcassets", "AppIcon.appiconset"))
    default.convert("RGB").save(os.path.join(wicon, "icon-watch-1024.png"))
    write_contents(wicon, {"images": [{"filename": "icon-watch-1024.png", "idiom": "universal",
                                       "platform": "watchos", "size": "1024x1024"}], "info": INFO})

    # launch screen logo: the mark on a transparent square (light + dark), 220 pt
    shared = os.path.join(ROOT, "Shared", "SharedAssets.xcassets")
    for old in ("WeekdotIcon.imageset",):
        if os.path.isdir(os.path.join(shared, old)):
            import shutil
            shutil.rmtree(os.path.join(shared, old))
    p = ensure(os.path.join(shared, "WeekdotLogo.imageset"))
    for f in os.listdir(p):
        if f.endswith(".png"):
            os.remove(os.path.join(p, f))
    imgs = []
    for mode in ("light", "dark"):
        tile = rounded(icon_full("MON", "white" if mode == "light" else "black").resize((660, 660), Image.LANCZOS))
        for scale in (1, 2, 3):
            fn = f"weekdotlogo-{mode}@{scale}x.png"
            tile.resize((150 * scale, 150 * scale), Image.LANCZOS).save(os.path.join(p, fn))
            e = {"filename": fn, "idiom": "universal", "scale": f"{scale}x"}
            if mode == "dark":
                e["appearances"] = [{"appearance": "luminosity", "value": "dark"}]
            imgs.append(e)
    write_contents(p, {"images": imgs, "info": INFO})

    default = icon_full("MON")
    web = ensure(os.path.join(ROOT, "website", "assets"))
    r512 = rounded(default.resize((512, 512), Image.LANCZOS))
    r512.save(os.path.join(web, "icon.png"))
    default.resize((180, 180), Image.LANCZOS).convert("RGB").save(os.path.join(web, "apple-touch-icon.png"))
    r512.resize((64, 64), Image.LANCZOS).save(os.path.join(web, "favicon.png"))
    icon_mac("MON").resize((512, 512), Image.LANCZOS).save(os.path.join(web, "icon-mac.png"))
    card = Image.new("RGB", (1200, 630), INDIGO)
    t = rounded(default.resize((340, 340), Image.LANCZOS))
    card.paste(t, (430, 145), t)
    card.save(os.path.join(web, "og-image.png"))
    print("icons written")


# ---------- 1.1.4: alternate app icons (Settings > Display > App Icon) ----------
# id, iOS icon name, label, colors (band, tile, dots, wordmark)
VARIANTS = [
    ("night", "AppIcon-Night", dict(band=BLACK, tile=(28, 28, 30), dot=RED, text=RED)),
    ("red", "AppIcon-Red", dict(band=(178, 34, 30), tile=RED, dot=RED, text=WHITE)),
    ("blue", "AppIcon-Blue", dict(band=(37, 99, 235), tile=WHITE, dot=WHITE, text=(37, 99, 235))),
    ("green", "AppIcon-Green", dict(band=(22, 163, 74), tile=WHITE, dot=WHITE, text=(22, 163, 74))),
    ("purple", "AppIcon-Purple", dict(band=(124, 58, 237), tile=WHITE, dot=WHITE, text=(124, 58, 237))),
    ("pink", "AppIcon-Pink", dict(band=(236, 72, 153), tile=WHITE, dot=WHITE, text=(236, 72, 153))),
]
STANDARD = dict(band=RED, tile=WHITE, dot=WHITE, text=RED)
# Light icons get a dark version like the standard icon (band stays, black tile, black dots, white wordmark).
HAS_DARK = {"blue", "green", "purple", "pink"}


def dark_of(c):
    return dict(band=c["band"], tile=BLACK, dot=BLACK, text=WHITE)


def tinted_of():
    return dict(band=WHITE, tile=(0, 0, 0), dot=(0, 0, 0), text=WHITE)


def draw_colored(img, box, c, band=True, tile=True):
    """The Weekdot face in the given colors. band/tile=False leaves those transparent (Android foreground)."""
    d = ImageDraw.Draw(img)
    x0, y0, x1, _ = box
    w = x1 - x0
    k = w / 1024.0
    if tile:
        d.rectangle([x0, y0, x0 + w, y0 + w], fill=c["tile"])
    if band:
        d.rectangle([x0, y0, x0 + w, y0 + 318 * k], fill=c["band"])
    for i in range(7):
        cx = 272 + i * 80
        d.ellipse([x0 + (cx - 21) * k, y0 + (159 - 21) * k, x0 + (cx + 21) * k, y0 + (159 + 21) * k], fill=c["dot"])
    word = "Weekdot"
    size = int(w * 0.285)
    f = font("Inter-ExtraBold.otf", size)
    while d.textlength(word, font=f) > w * 0.80 and size > 10:
        size -= max(1, size // 50)
        f = font("Inter-ExtraBold.otf", size)
    bb = d.textbbox((0, 0), word, font=f)
    tw, th = bb[2] - bb[0], bb[3] - bb[1]
    d.text((x0 + (w - tw) / 2 - bb[0], y0 + 318 * k + (706 * k - th) / 2 - bb[1] - 10 * k), word, font=f, fill=c["text"])


def colored_full(c, size=1024):
    img = Image.new("RGBA", (1024 * S, 1024 * S), c["tile"] + (255,))
    draw_colored(img, (0, 0, 1024 * S, 1024 * S), c)
    return img.resize((size, size), Image.LANCZOS)


def colored_mac(c, size=512):
    big = Image.new("RGBA", (1024 * S, 1024 * S), (0, 0, 0, 0))
    sh = Image.new("RGBA", big.size, (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle([100 * S, 114 * S, 924 * S, 938 * S], radius=185 * S, fill=(0, 0, 0, 80))
    big.alpha_composite(sh.filter(ImageFilter.GaussianBlur(14 * S)))
    face = Image.new("RGBA", (824 * S, 824 * S), c["tile"] + (255,))
    draw_colored(face, (0, 0, 824 * S, 824 * S), c)
    m = Image.new("L", face.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, 824 * S - 1, 824 * S - 1], radius=185 * S, fill=255)
    face.putalpha(m)
    big.alpha_composite(face, (100 * S, 100 * S))
    return big.resize((size, size), Image.LANCZOS)


def hexc(c):
    return "#%02X%02X%02X" % c


def alternates():
    """Writes only the alternate icons (the default icon files stay untouched)."""
    xc = os.path.join(ROOT, "Weekdot", "Assets.xcassets")
    res = os.path.join(ROOT, "android", "app", "src", "main", "res")
    densities = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
    for vid, name, c in [("standard", None, STANDARD)] + VARIANTS:
        full = colored_full(c)
        if name:
            # iOS / iPadOS alternate icon (fixed look, no dark/tinted variants)
            p = ensure(os.path.join(xc, name + ".appiconset"))
            full.convert("RGB").save(os.path.join(p, "icon-1024.png"))
            imgs = [{"filename": "icon-1024.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"}]
            if vid in HAS_DARK:
                colored_full(dark_of(c)).convert("RGB").save(os.path.join(p, "icon-dark-1024.png"))
                colored_full(tinted_of()).convert("RGB").save(os.path.join(p, "icon-tinted-1024.png"))
                imgs += [{"appearances": [{"appearance": "luminosity", "value": "dark"}], "filename": "icon-dark-1024.png",
                          "idiom": "universal", "platform": "ios", "size": "1024x1024"},
                         {"appearances": [{"appearance": "luminosity", "value": "tinted"}], "filename": "icon-tinted-1024.png",
                          "idiom": "universal", "platform": "ios", "size": "1024x1024"}]
            write_contents(p, {"images": imgs, "info": INFO})
            # Mac: Dock icon while Weekdot runs
            p = ensure(os.path.join(xc, "MacIcon-" + vid + ".imageset"))
            colored_mac(c, 512).save(os.path.join(p, "macicon.png"))
            write_contents(p, {"images": [{"filename": "macicon.png", "idiom": "universal"}], "info": INFO})
        # preview in the picker (60 pt @3x, square; the view rounds it)
        p = ensure(os.path.join(xc, "IconPreview-" + vid + ".imageset"))
        full.resize((180, 180), Image.LANCZOS).convert("RGB").save(os.path.join(p, "preview@3x.png"))
        write_contents(p, {"images": [{"filename": "preview@3x.png", "idiom": "universal", "scale": "3x"}], "info": INFO})
        # Android: preview in the picker
        prev = ensure(os.path.join(res, "drawable-nodpi"))
        rounded(full.resize((180, 180), Image.LANCZOS), 0.22).save(os.path.join(prev, f"icon_preview_{vid}.png"))
        if not name:
            continue
        # Android adaptive icon: background (tile + band to the edge) + foreground (dots + wordmark)
        with open(os.path.join(res, "drawable", f"ic_launcher_background_{vid}.xml"), "w") as f:
            f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                    f'<!-- 1.1.4: background of the "{vid}" app icon (generated by tools/make_icons.py). -->\n'
                    '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp"\n'
                    '    android:viewportWidth="108" android:viewportHeight="108">\n'
                    f'    <path android:fillColor="{hexc(c["tile"])}" android:pathData="M0,0h108v108h-108z"/>\n'
                    f'    <path android:fillColor="{hexc(c["band"])}" android:pathData="M0,0h108v38.84h-108z"/>\n'
                    '</vector>\n')
        with open(os.path.join(res, "mipmap-anydpi-v26", f"ic_launcher_{vid}.xml"), "w") as f:
            f.write('<?xml version="1.0" encoding="utf-8"?>\n'
                    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                    f'    <background android:drawable="@drawable/ic_launcher_background_{vid}"/>\n'
                    f'    <foreground android:drawable="@mipmap/ic_launcher_foreground_{vid}"/>\n'
                    '    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>\n'
                    '</adaptive-icon>\n')
        for dname, m in densities.items():
            fg_px = int(108 * m)
            big = Image.new("RGBA", (432 * S, 432 * S), (0, 0, 0, 0))
            draw_colored(big, (56 * S, 56 * S, 376 * S, 376 * S), c, band=False, tile=False)
            big.resize((fg_px, fg_px), Image.LANCZOS).save(os.path.join(res, f"mipmap-{dname}", f"ic_launcher_foreground_{vid}.png"))
            legacy = rounded(full.resize((int(48 * m), int(48 * m)), Image.LANCZOS), 0.18)
            legacy.save(os.path.join(res, f"mipmap-{dname}", f"ic_launcher_{vid}.png"))
    print("alternate icons written")


if __name__ == "__main__":
    import sys
    if "--alternates" in sys.argv:
        alternates()
    else:
        main()
        alternates()
