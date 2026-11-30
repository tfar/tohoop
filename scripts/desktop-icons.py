#!/usr/bin/env python3
"""Draws the desktop app icons from the Android launcher design (house with a check mark).

Writes desktopApp/icons/tohoop.png, .icns and .ico. Needs Pillow. Run from the repository root:
    python3 scripts/desktop-icons.py
"""
import os

from PIL import Image, ImageDraw

SIZE = 1024
SCALE = SIZE / 108  # The Android vector uses a 108 x 108 viewport.
BACKGROUND = (0x00, 0x69, 0x6E, 255)
HOUSE = (255, 255, 255, 255)
CHECK = (0xFF, 0xB8, 0x6E, 255)


def points(*xy):
    return [(x * SCALE, y * SCALE) for x, y in xy]


def draw() -> Image.Image:
    image = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    canvas = ImageDraw.Draw(image)
    # macOS style: a rounded square with a margin.
    margin = SIZE * 0.1
    canvas.rounded_rectangle((margin, margin, SIZE - margin, SIZE - margin), radius=SIZE * 0.18, fill=BACKGROUND)
    width = round(5 * SCALE)
    # The path runs on past its start, so the closing corner gets a round join too.
    house = points((34, 52), (54, 34), (74, 52), (74, 74), (34, 74), (34, 52), (54, 34))
    canvas.line(house, fill=HOUSE, width=width, joint="curve")
    canvas.line(points((44, 60), (51, 67), (65, 53)), fill=CHECK, width=width, joint="curve")
    for x, y in [points((44, 60))[0], points((65, 53))[0]]:
        r = width / 2
        canvas.ellipse((x - r, y - r, x + r, y + r), fill=CHECK)
    return image


def main() -> None:
    icon = draw()
    icon.save("desktopApp/icons/tohoop.png")
    icon.save("desktopApp/icons/tohoop.icns")
    icon.save("desktopApp/icons/tohoop.ico", sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    # Runtime icons (ADR-0025): the window icon and the tray icon. The OS scales the tray icon down.
    resources = "desktopApp/src/main/resources/icons"
    os.makedirs(resources, exist_ok=True)
    icon.resize((256, 256), Image.LANCZOS).save(f"{resources}/window.png")
    icon.resize((64, 64), Image.LANCZOS).save(f"{resources}/tray.png")


if __name__ == "__main__":
    main()
