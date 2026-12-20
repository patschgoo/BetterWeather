"""Builds the README pictures in docs/store from the app's own screen renders.

The renders come from the Robolectric render tests (`./gradlew test` writes them to
app/build/screenshots/). Run:

    python3 docs/store/make_images.py app/build/screenshots docs/store [app/src/main/res/drawable-nodpi]

With the third folder it also writes the widget picker previews (preview_*.webp) there.

Needs Pillow and the Inter font (falls back to DejaVu Sans).
"""

import os
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

SRC, OUT = sys.argv[1], sys.argv[2]
SCALE = 2  # draw at 2x and keep it: GitHub shows the pictures at half size

BG_TOP = (16, 20, 32)
BG_BOTTOM = (10, 12, 18)
ACCENT = (154, 167, 255)
TEXT = (238, 240, 246)
MUTED = (160, 166, 182)


def font(weight, size):
    names = {
        "bold": ["/usr/share/fonts/opentype/inter/Inter-SemiBold.otf", "DejaVuSans-Bold.ttf"],
        "regular": ["/usr/share/fonts/opentype/inter/Inter-Regular.otf", "DejaVuSans.ttf"],
    }[weight]
    for name in names:
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


def shot(name):
    return Image.open(os.path.join(SRC, name)).convert("RGBA")


def background(w, h, glow=(40, 52, 110)):
    img = Image.new("RGB", (w, h))
    px = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(h - 1, 1)
        px.line([(0, y), (w, y)], fill=tuple(int(a + (b - a) * t) for a, b in zip(BG_TOP, BG_BOTTOM)))
    # A soft glow in the upper right, done at quarter size.
    small = Image.new("RGBA", (w // 4, h // 4), (0, 0, 0, 0))
    ImageDraw.Draw(small).ellipse(
        [w // 4 * 0.45, -h // 4 * 0.6, w // 4 * 1.2, h // 4 * 0.7], fill=glow + (150,)
    )
    small = small.filter(ImageFilter.GaussianBlur(w // 40))
    img.paste(small.resize((w, h)), (0, 0), small.resize((w, h)))
    return img.convert("RGBA")


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.width - 1, img.height - 1], radius, fill=255)
    out = img.copy()
    out.putalpha(mask)
    return out


def phone(img, width):
    """A screen render in a simple dark phone frame."""
    h = round(img.height * width / img.width)
    short = min(width, h)
    screen = rounded(img.resize((width, h), Image.LANCZOS), short // 14)
    pad = max(short // 32, 4)
    frame = Image.new("RGBA", (width + pad * 2, h + pad * 2), (0, 0, 0, 0))
    ImageDraw.Draw(frame).rounded_rectangle(
        [0, 0, frame.width - 1, frame.height - 1], short // 11, fill=(28, 30, 38, 255), outline=(60, 64, 78, 255), width=2
    )
    frame.alpha_composite(screen, (pad, pad))
    return frame


def shadowed(base, item, xy, blur=18):
    sh = Image.new("RGBA", item.size, (0, 0, 0, 0))
    sh.putalpha(item.getchannel("A").point(lambda a: a * 0.55))
    big = Image.new("RGBA", (item.width + blur * 4, item.height + blur * 4), (0, 0, 0, 0))
    big.alpha_composite(sh, (blur * 2, blur * 2))
    big = big.filter(ImageFilter.GaussianBlur(blur))
    base.alpha_composite(big, (xy[0] - blur * 2, xy[1] - blur * 2 + blur // 2))
    base.alpha_composite(item, xy)


def logo(size):
    """The app icon (forecast lines on night blue), drawn at 4x and scaled down for smooth edges."""
    k = 4
    n = size * k
    art = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    grad = Image.new("RGBA", (n, n))
    gd = ImageDraw.Draw(grad)
    for y in range(n):
        t = y / (n - 1)
        gd.line([(0, y), (n, y)], fill=tuple(int(a + (b - a) * t) for a, b in zip((42, 55, 98), (13, 18, 32))) + (255,))
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, n - 1, n - 1], n // 4, fill=255)
    art.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(art)
    # The icon's 108-unit canvas, showing its middle 80 units.
    off, u = 14, n / 80

    def curve(p0, p1, p2, p3):
        pts = []
        for i in range(41):
            t = i / 40
            x = (1 - t) ** 3 * p0[0] + 3 * (1 - t) ** 2 * t * p1[0] + 3 * (1 - t) * t * t * p2[0] + t ** 3 * p3[0]
            y = (1 - t) ** 3 * p0[1] + 3 * (1 - t) ** 2 * t * p1[1] + 3 * (1 - t) * t * t * p2[1] + t ** 3 * p3[1]
            pts.append(((x - off) * u, (y - off) * u))
        return pts

    def stroke(pts, width, color):
        w = int(width * u)
        d.line(pts, fill=color, width=w, joint="curve")
        for x, y in (pts[0], pts[-1]):
            d.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=color)

    lines = [((25, 48), (40, 17.6), (55, 87.8), (83, 50), (110, 168, 255)), ((25, 55), (40, 28.8), (55, 82.9), (83, 50), (255, 138, 92)),
             ((25, 62), (40, 40), (55, 78), (83, 50), (63, 209, 155)), ((25, 69), (40, 51.2), (55, 73.1), (83, 50), (240, 138, 208)),
             ((25, 76), (40, 62.4), (55, 68.2), (83, 50), (255, 197, 61))]
    for a0, a1, a2, a3, c in lines:
        stroke(curve(a0, a1, a2, a3), 2.6, c + (205,))
    stroke(curve((25, 62), (40, 40), (55, 78), (83, 50)), 6, (255, 255, 255, 255))
    d.ellipse([(63 - off) * u, (29 - off) * u, (77 - off) * u, (43 - off) * u], fill=(255, 196, 77, 255))
    return art.resize((size, size), Image.LANCZOS)


def feature_graphic():
    w, h = 1024 * SCALE, 500 * SCALE
    img = background(w, h)
    d = ImageDraw.Draw(img)
    s = SCALE
    img.alpha_composite(logo(76 * s), (64 * s, 116 * s))
    d.text((158 * s, 154 * s), "BetterWeather", font=font("bold", 46 * s), fill=TEXT, anchor="lm")
    d.text((64 * s, 228 * s), "Nine forecasts.\nOne honest answer.", font=font("bold", 38 * s), fill=TEXT, spacing=6 * s)
    d.text((64 * s, 340 * s), "Compare weather models side by side\nand see where they agree.", font=font("regular", 19 * s), fill=MUTED, spacing=8 * s)
    back = phone(shot("compare-48h-navy.png"), 250 * s)
    front = phone(shot("today-darkgrey.png"), 270 * s)
    shadowed(img, back, (760 * s, 70 * s))
    shadowed(img, front, (548 * s, 36 * s))
    img.convert("RGB").save(os.path.join(OUT, "feature-graphic.png"))


SCREENS = [
    ("00-today.png", "today-darkgrey.png"),
    ("10-places.png", "places-open-row.png"),
    ("11-settings.png", "settings-main.png"),
    ("01-compare.png", "compare-48h-navy.png"),
    ("02-focus.png", "compare-base.png"),
    ("03-ten-days.png", "compare-10d-navy.png"),
    ("04-day-table.png", "compare-day-table.png"),
    ("05-radar.png", "map-rain-radar-now.png"),
    ("06-rain-forecast.png", "map-rain-forecast-6h.png"),
    ("07-temperature-map.png", "map-temperature.png"),
    ("08-wind-map.png", "map-wind.png"),
    ("09-black.png", "compare-48h-black.png"),
]


def screens():
    for out, src in SCREENS:
        im = shot(src).convert("RGB")
        im.save(os.path.join(OUT, out))


def topic(name, items, label_font=None, gap=36, pad=48, label_gap=40):
    """A dark card with labelled pictures in a row, like the widget topic picture."""
    lf = label_font or font("regular", 26)
    hmax = max(i.height for _, i in items)
    w = pad * 2 + sum(i.width for _, i in items) + gap * (len(items) - 1)
    h = pad * 2 + label_gap + hmax
    img = background(w, h)
    d = ImageDraw.Draw(img)
    x = pad
    for label, item in items:
        d.text((x, pad - 6), label, font=lf, fill=(210, 214, 226))
        shadowed(img, item, (x, pad + label_gap), blur=12)
        x += item.width + gap
    img = rounded(img, 36)
    img.save(os.path.join(OUT, name))


def topics():
    p = lambda f, wd=300: phone(shot(f), wd)
    topic("topic-today.png", [
        ("Today", p("today-darkgrey.png")),
        ("Light", p("today-light.png")),
        ("Your places", p("places-list.png")),
        ("A place opened", p("places-open-row.png")),
    ])
    topic("topic-settings.png", [
        ("Settings", p("settings-main.png")),
        ("Notifications", p("settings-notifications.png")),
        ("Sources", p("settings-sources.png")),
        ("Light", p("settings-main-light.png")),
    ])
    topic("topic-compare.png", [
        ("48 hours", p("compare-48h-navy.png")),
        ("10 days", p("compare-10d-navy.png")),
        ("Light", p("compare-48h-light.png")),
        ("Landscape", phone(shot("compare-48h-landscape.png"), 650)),
    ])
    topic("topic-consensus.png", [
        ("Median and spread", p("compare-48h-darkgrey.png")),
        ("Every source for one day", p("compare-day-table.png")),
        ("Soft light", p("compare-10d-soft.png")),
    ])
    topic("topic-maps.png", [
        ("Rain radar", p("map-rain-radar-now.png")),
        ("Rain forecast", p("map-rain-forecast-6h.png")),
        ("Temperature", p("map-temperature.png")),
        ("Wind", p("map-wind.png")),
    ])
    topic("topic-look.png", [
        ("Soft light", p("compare-10d-soft.png", 240)),
        ("Light", p("compare-48h-light.png", 240)),
        ("Dark grey", p("compare-48h-darkgrey.png", 240)),
        ("Black", p("compare-48h-black.png", 240)),
        ("Navy", p("compare-48h-navy.png", 240)),
    ])
    widgets()


def widgets():
    lf = font("regular", 26)
    rows = [
        [("Weather · 1 × 1", "smart-weather-1x1.png"), ("2 × 1", "smart-weather-2x1.png"), ("2 × 2", "smart-weather-2x2.png"), ("4 × 1", "smart-weather-4x1.png")],
        [("Weather · 4 × 2", "smart-weather-4x2.png"), ("Weather · 4 × 3", "smart-weather-4x3.png")],
        [("Clock · 3 × 1", "smart-clock-3x1.png"), ("Clock · 4 × 2 (clock and rain look)", "smart-clock-4x2-rain.png")],
        [("Rain radar · 4 × 2 (three pictures look)", "smart-radar-4x2-frames.png"), ("Wind · 2 × 2", "widget-wind-dial.png")],
        [("Places · 4 × 1", "widget-places-strip-glass.png"), ("Ring look · 1 × 1", "smart-weather-1x1-ring.png")],
    ]
    pad, gap, lg = 48, 36, 40
    # Lay out row by row.
    placed, y, width = [], pad, 0
    for row in rows:
        x, rh = pad, 0
        for label, f in row:
            im = shot(f)
            placed.append((label, im, x, y))
            x += im.width + gap
            rh = max(rh, im.height)
        width = max(width, x - gap + pad)
        y += lg + rh + gap
    img = background(width, y - gap + pad, glow=(50, 80, 140))
    d = ImageDraw.Draw(img)
    for label, im, x, yy in placed:
        d.text((x, yy - 6), label, font=lf, fill=(210, 214, 226))
        shadowed(img, im, (x, yy + lg), blur=10)
    rounded(img, 36).save(os.path.join(OUT, "topic-widgets.png"))


# The phone's widget picker shows these pictures; the widget's own xml names them as android:previewImage.
PREVIEWS = {
    "square": "widget-square-glass.png", "big_clock_glass": "widget-clock-big-glass.png", "wind_dial": "widget-wind-dial.png",
    "places": "widget-places-strip-glass.png", "radar_small": "widget-radar-small-glass.png",
    "changes": "widget-changes-glass.png",
}


def previews(res):
    os.makedirs(res, exist_ok=True)
    for name, src in PREVIEWS.items():
        # The render's wallpaper stays behind the widget, with rounded corners like a home screen cell.
        rounded(shot(src), 24).save(os.path.join(res, f"preview_{name}.webp"), quality=88, method=6)


if __name__ == "__main__":
    if len(sys.argv) > 3:
        previews(sys.argv[3])
    os.makedirs(OUT, exist_ok=True)
    feature_graphic()
    screens()
    topics()
