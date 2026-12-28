#!/usr/bin/env python3
"""Builds the Stationly Board typeface from regular.txt, bold.txt and clock.txt.

    python3 tools/boardfont/build.py        (needs fontTools; brotli for the web files)

The letters of a platform sign are LEDs, so the font is drawn that way: every
glyph is a pattern of round dots on one grid, and the em is ten dots. A size of
N x 10 pixels therefore puts each LED on whole pixels, and text laid out in
multiples of a dot lines up with the unlit LEDs drawn behind it.

Our own drawing, so there is no licence to carry. The same bytes go to every
surface; never edit a .ttf by hand.
"""
import pathlib
import sys

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.tables import ttProgram

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
DOT = 100          # one LED, in font units; the em is ten
LIT = 88           # how much of its cell a lit LED fills
CAP_ROWS = 7
CLOCK_ROWS = 10
# A line is twelve dots: two clear, seven of capital, two below the line, one clear.
DESCENT = 300
FIXED_TIME = 3_880_000_000   # the same input gives the same bytes

# Characters that are another one's drawing.
SAME = {
    "’": "'", "‘": "'", "`": "'", "´": "'",
    "“": '"', "”": '"',
    "–": "-", "—": "-", "‑": "-", "−": "-",
    " ": " ", " ": " ", " ": " ",
}
# Accents over small letters: rows above the letter's own, by name.
MARKS = {
    "acute": ["...X", "..X."], "grave": ["X...", ".X.."], "circ": [".XX.", "X..X"],
    "uml": ["....", "X..X"], "tilde": [".X.X", "X.X."], "ring": [".XX.", ".XX."],
}
ACCENTED = {
    "acute": "áéíóúý", "grave": "àèìòù", "circ": "âêîôûŵŷ", "uml": "äëïöüÿ", "tilde": "ãñõ", "ring": "å",
}
BASES = {
    **dict(zip("áéíóúý", "aeiouy")), **dict(zip("àèìòù", "aeiou")), **dict(zip("âêîôûŵŷ", "aeiouwy")),
    **dict(zip("äëïöüÿ", "aeiouy")), **dict(zip("ãñõ", "ano")), "å": "a",
}


def read(path, tall):
    """{char: (rows, rows above the top of a capital)}"""
    glyphs, name = {}, None
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if line.startswith("= "):
            name = " " if line[2:] == "space" else line[2:]
            if len(name) != 1 or name in glyphs:
                sys.exit(f"{path.name}:{n}: bad or repeated glyph {name!r}")
            glyphs[name] = []
        elif line.startswith("# ") or line == "#" or not line.strip():
            continue
        elif name is None or set(line) - {".", "X"}:
            sys.exit(f"{path.name}:{n}: {line!r}")
        else:
            glyphs[name].append(line)
    for char, rows in glyphs.items():
        if len({len(r) for r in rows}) != 1 or len(rows) > tall + 2:
            sys.exit(f"{path.name}: {char!r} has uneven or too many rows")
    return {c: (rows, 0) for c, rows in glyphs.items()}


def with_accents(glyphs):
    for mark, letters in ACCENTED.items():
        for char in letters:
            rows, _ = glyphs[BASES[char]]
            top = MARKS[mark]
            width = max(len(rows[0]), 4)
            centre = lambda r: r.center(width, ".") if (width - len(r)) % 2 == 0 else ("." + r).ljust(width, ".")[:width]
            body = [centre(r) for r in rows]
            if BASES[char] == "i":
                body[0] = "." * width      # the accent stands in for its dot
            body[0] = "".join("X" if "X" in p else "." for p in zip(body[0], centre(top[1])))
            glyphs[char] = ([centre(top[0])] + body, 1)
    return glyphs


def circle(pen, radius):
    """A round LED: eight quadratic arcs, clockwise."""
    import math
    r, k = radius, radius / math.cos(math.pi / 8)
    on = [(round(r * math.cos(-i * math.pi / 4)), round(r * math.sin(-i * math.pi / 4))) for i in range(8)]
    off = [(round(k * math.cos(-(i + .5) * math.pi / 4)), round(k * math.sin(-(i + .5) * math.pi / 4))) for i in range(8)]
    pen.moveTo(on[0])
    for i in range(8):
        pen.qCurveTo(off[i], on[(i + 1) % 8])
    pen.closePath()


def build(source, family, style, weight, tall=CAP_ROWS):
    glyphs = read(HERE / source, tall)
    if tall == CAP_ROWS:
        glyphs = with_accents(glyphs)
    ascent = (tall + 2) * DOT
    names = {c: f"uni{ord(c):04X}" for c in glyphs}
    order = [".notdef", "led"] + [names[c] for c in glyphs]
    cmap = {ord(c): names[c] for c in glyphs}
    cmap.update({ord(a): names[b] for a, b in SAME.items() if ord(a) not in cmap and b in names})

    outlines, metrics = {}, {}
    pen = TTGlyphPen(None)
    pen.moveTo((50, 0)); pen.lineTo((50, 700)); pen.lineTo((450, 700)); pen.lineTo((450, 0)); pen.closePath()
    pen.moveTo((100, 50)); pen.lineTo((400, 50)); pen.lineTo((400, 650)); pen.lineTo((100, 650)); pen.closePath()
    outlines[".notdef"], metrics[".notdef"] = pen.glyph(), (600, 50)
    pen = TTGlyphPen(None)
    circle(pen, LIT / 2)
    outlines["led"], metrics["led"] = pen.glyph(), (0, -LIT // 2)

    for char, (rows, above) in glyphs.items():
        pen = TTGlyphPen({"led": None})
        lit = [(c, r) for r, row in enumerate(rows) for c, x in enumerate(row) if x == "X"]
        for c, r in lit:
            # Not rounded to whole pixels: an LED must not move off its own grid.
            pen.addComponent("led", (1, 0, 0, 1, c * DOT + DOT // 2, (tall - 1 - r + above) * DOT + DOT // 2))
        glyph = pen.glyph(componentFlags=0)
        outlines[names[char]] = glyph
        left = min((c for c, _ in lit), default=0) * DOT + (DOT - LIT) // 2 if lit else 0
        metrics[names[char]] = ((len(rows[0]) + 1) * DOT, left)

    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(outlines, validateGlyphFormat=False)
    fb.setupHorizontalMetrics(metrics)
    fb.setupHorizontalHeader(ascent=ascent, descent=-DESCENT)
    fb.setupNameTable({
        "familyName": family, "styleName": style, "uniqueFontIdentifier": f"{family.replace(' ', '')}-{style};1",
        "fullName": f"{family} {style}", "psName": f"{family.replace(' ', '')}-{style}", "version": "Version 1.000",
        "copyright": "Drawn for Stationly.",
    }, mac=False)
    fb.setupOS2(
        version=4,
        sTypoAscender=ascent, sTypoDescender=-DESCENT, sTypoLineGap=0, usWinAscent=ascent + 100, usWinDescent=DESCENT,
        sxHeight=500, sCapHeight=tall * DOT, usWeightClass=weight, fsSelection=(1 << 7) | ((1 << 5) if weight >= 700 else (1 << 6)),
        achVendID="STLY", xAvgCharWidth=500,
    )
    fb.setupPost(isFixedPitch=0, underlinePosition=-150, underlineThickness=80)
    font = fb.font
    font["head"].macStyle = 1 if weight >= 700 else 0
    font["head"].created = font["head"].modified = FIXED_TIME
    font.recalcTimestamp = False
    # Android's FreeType auto-hints a TrueType font that carries no program of
    # its own, which would pull the LEDs off their grid. This one only sets the
    # usual drop-out control, and pads itself past the size FreeType takes for
    # "none" (7 bytes).
    prep = newTable("prep")
    prep.program = ttProgram.Program()
    prep.program.fromAssembly(["PUSHW[]", "511", "SCANCTRL[]", "PUSHB[]", "4", "SCANTYPE[]", "PUSHB[]", "0", "POP[]", "PUSHB[]", "0", "POP[]"])
    font["prep"] = prep
    gasp = newTable("gasp")
    gasp.version, gasp.gaspRange = 1, {0xFFFF: 0x000A}
    font["gasp"] = gasp
    return font


def main():
    fonts = {
        "regular": build("regular.txt", "Stationly Board", "Regular", 400),
        "bold": build("bold.txt", "Stationly Board", "Bold", 700),
        "clock": build("clock.txt", "Stationly Board Clock", "Regular", 400, tall=CLOCK_ROWS),
    }
    folders = [
        ROOT / "composeApp/src/commonMain/composeResources/font",   # the app, both platforms
        ROOT / "android/app/src/main/res/font",                     # the Android widget
        ROOT / "iosApp/StationlyWidget",                            # the iOS widget
    ]
    web = ROOT / "web/src/static/fonts"
    for name, font in fonts.items():
        for folder in folders:
            folder.mkdir(parents=True, exist_ok=True)
            font.save(folder / f"board_{name}.ttf")
        size = (folders[0] / f"board_{name}.ttf").stat().st_size
        print(f"{name}: {len(font.getGlyphOrder()) - 2} glyphs, {size / 1024:.1f} KB")
        try:
            import brotli  # noqa: F401
        except ImportError:
            print("  no brotli: the web file was not written")
            continue
        web.mkdir(parents=True, exist_ok=True)
        font.flavor = "woff2"
        font.save(web / f"stationly-board-{name}.woff2")


if __name__ == "__main__":
    main()
