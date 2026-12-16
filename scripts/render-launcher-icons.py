"""Draw launcher icons so the status circle and task count stay inside the adaptive mask."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
DRAWABLE = ROOT / "android" / "app" / "src" / "main" / "res" / "drawable"
SCALE = 4
SIZE = 108 * SCALE
FONT_PATH = Path(r"C:\Windows\Fonts\segoeuib.ttf")
if not FONT_PATH.exists():
    FONT_PATH = Path(r"C:\Windows\Fonts\arialbd.ttf")

ONLINE = {
    "house": (0xF4, 0xEF, 0xE6, 255),
    "dot": (0x2F, 0x9E, 0x44, 255),
}
OFFLINE = {
    "house": (0xC9, 0xC2, 0xB6, 255),
    "dot": (0x8A, 0x81, 0x78, 255),
}
DOOR = (0x1C, 0x19, 0x14, 255)


def u(value: float) -> float:
    return value * SCALE


def label_for(count: int) -> str | None:
    if count <= 0:
        return None
    if count >= 100:
        return "99+"
    return str(count)


def fit_font(text: str, max_width: float) -> ImageFont.FreeTypeFont:
    size = 34
    while size > 12:
        font = ImageFont.truetype(str(FONT_PATH), size)
        left, top, right, bottom = font.getbbox(text)
        if right - left <= max_width:
            return font
        size -= 1
    return ImageFont.truetype(str(FONT_PATH), 12)


def draw_foreground(online: bool, count: int) -> Image.Image:
    colors = ONLINE if online else OFFLINE
    house = colors["house"]
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.polygon([(u(34), u(60)), (u(54), u(30)), (u(74), u(60))], fill=house)
    draw.rectangle([u(48), u(60), u(60), u(72)], fill=DOOR)

    text = label_for(count)
    if text:
        cx, cy, radius = u(70), u(36), u(12)
        draw.ellipse(
            [cx - radius, cy - radius, cx + radius, cy + radius],
            outline=house,
            width=max(2, int(u(1.6))),
        )
        font = fit_font(text, radius * 1.35)
        left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
        draw.text(
            (cx - (right - left) / 2 - left, cy - (bottom - top) / 2 - top),
            text,
            font=font,
            fill=house,
        )

    cx, cy, outer, inner = u(68), u(70), u(11), u(8)
    draw.ellipse([cx - outer, cy - outer, cx + outer, cy + outer], fill=house)
    draw.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=colors["dot"])
    return img


def adaptive_xml(side: str) -> str:
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        f'    <background android:drawable="@drawable/ic_launcher_bg_{side}" />\n'
        f'    <foreground android:drawable="@drawable/ic_launcher_fg_{side}" />\n'
        "</adaptive-icon>\n"
    )


def resource_suffix(count: int) -> str:
    if count <= 0:
        return ""
    if count >= 100:
        return "_99plus"
    return f"_{count}"


def main() -> None:
    DRAWABLE.mkdir(parents=True, exist_ok=True)
    for old in list(DRAWABLE.glob("ic_launcher_online*.png")) + list(DRAWABLE.glob("ic_launcher_offline*.png")):
        old.unlink()

    (DRAWABLE / "ic_launcher_bg_online.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
        '    <solid android:color="#9A3B12" />\n'
        "</shape>\n",
        encoding="utf-8",
    )
    (DRAWABLE / "ic_launcher_bg_offline.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">\n'
        '    <solid android:color="#5C4A3A" />\n'
        "</shape>\n",
        encoding="utf-8",
    )

    for online, side in ((True, "online"), (False, "offline")):
        for count in range(0, 101):
            suffix = resource_suffix(count)
            fg_name = f"ic_launcher_fg_{side}{suffix}"
            icon_name = f"ic_launcher_{side}{suffix}"
            draw_foreground(online, count).save(DRAWABLE / f"{fg_name}.png")
            xml = adaptive_xml(side).replace(
                f"ic_launcher_fg_{side}",
                fg_name,
            )
            (DRAWABLE / f"{icon_name}.xml").write_text(xml, encoding="utf-8")

    print("wrote launcher icons", DRAWABLE)


if __name__ == "__main__":
    main()
