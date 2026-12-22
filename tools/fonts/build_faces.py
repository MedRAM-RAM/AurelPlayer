#!/usr/bin/env python3
"""Makes the fonts of the player: each is an Arabic face and a Latin one that suits it, merged into one file per weight.

    python3 tools/fonts/build_faces.py work_folder [name...]

The faces come from github.com/google/fonts and are kept in the work folder; the results go to player/src/main/res/font.
Needs the package fonttools. All of the faces are under the SIL Open Font License (licenses/OFL-*.txt). "Plex" is a reserved
name there, so the font made of IBM Plex is called Aurel.

One file for both scripts, because subtitles are drawn by a view that takes a single font, and Latin letters fall back to the
device's otherwise. Every font gets the same line height, and the scales below make their letters about as large as each other's.
"""
import os
import sys
import tempfile
import urllib.request
from hashlib import sha256

from fontTools import subset
from fontTools.merge import Merger, Options as MergeOptions
from fontTools.ttLib import TTFont, newTable
from fontTools.ttLib.scaleUpem import scale_upem
from fontTools.varLib import instancer

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../player/src/main/res/font")
SOURCE = "https://raw.githubusercontent.com/google/fonts/main/ofl/"
UPEM, ASCENT, DESCENT = 1000, 950, 440


def span(*ranges):
    return {c for first, last in ranges for c in range(first, last + 1)}


ARABIC = span((0x600, 0x60F), (0x61B, 0x6D5), (0x6EE, 0x6FF), (0x750, 0x77F), (0xFB50, 0xFBFF), (0xFC5E, 0xFC63), (0xFDF2, 0xFDF2), (0xFDFC, 0xFDFC), (0xFE70, 0xFEFC))
LATIN = span((0x20, 0x7E), (0xA0, 0x24F), (0x250, 0x2AF), (0x2B9, 0x2DF), (0x300, 0x338), (0x370, 0x3FF), (0x400, 0x4FF), (0x1E00, 0x1EFF),
             (0x2000, 0x206F), (0x2070, 0x209C), (0x20A0, 0x20C0), (0x2113, 0x2122), (0x2150, 0x215E), (0x2190, 0x2199), (0x2200, 0x2265),
             (0x25A0, 0x25FF), (0x2600, 0x26FF), (0x2713, 0x2717))

# name: (its name in the file, Arabic, Latin, size of each, weight of each when regular); a pair of files is (regular, bold)
FACES = {
    "naskh": ("Aurel Naskh", "notonaskharabic/NotoNaskhArabic[wght].ttf", "roboto/Roboto[wdth,wght].ttf", 1.05, 1.0, 400, 400),
    "aurel": ("Aurel Sans", ("ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf", "ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf"), "ibmplexsans/IBMPlexSans[wdth,wght].ttf", 1.02, 1.0, 400, 400),
    "cairo": ("Aurel Cairo", "cairo/Cairo[slnt,wght].ttf", "exo2/Exo2[wght].ttf", 0.97, 1.0, 450, 420),
    "tajawal": ("Aurel Tajawal", ("tajawal/Tajawal-Medium.ttf", "tajawal/Tajawal-Bold.ttf"), "nunitosans/NunitoSans[YTLC,opsz,wdth,wght].ttf", 0.99, 1.03, 400, 450),
    "almarai": ("Aurel Almarai", ("almarai/Almarai-Regular.ttf", "almarai/Almarai-Bold.ttf"), "notosans/NotoSans[wdth,wght].ttf", 0.96, 0.97, 400, 400),
    "kufi": ("Aurel Kufi", "notokufiarabic/NotoKufiArabic[wght].ttf", "montserrat/Montserrat[wght].ttf", 0.93, 0.94, 400, 480),
    "readex": ("Aurel Readex", "readexpro/ReadexPro[HEXP,wght].ttf", "readexpro/ReadexPro[HEXP,wght].ttf", 0.94, 0.95, 380, 370),
    "vazir": ("Aurel Vazir", "vazirmatn/Vazirmatn[wght].ttf", "roboto/Roboto[wdth,wght].ttf", 1.0, 1.0, 400, 400),
    "amiri": ("Aurel Amiri", ("amiri/Amiri-Regular.ttf", "amiri/Amiri-Bold.ttf"), "ebgaramond/EBGaramond[wght].ttf", 1.08, 1.1, 400, 480),
}
# Its joined forms are thousands of glyphs, which weigh more than they show at the size of a subtitle.
PLAIN = {"amiri"}

# What the faces were when the fonts of the app were made: the beginning of each file's SHA-256.
SEEN = {
    "notonaskharabic/NotoNaskhArabic[wght].ttf": "67b5a525a661b607",
    "roboto/Roboto[wdth,wght].ttf": "d7598e12c5dbef09",
    "ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf": "6f611412270a132b",
    "ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf": "691e0c891a38637a",
    "ibmplexsans/IBMPlexSans[wdth,wght].ttf": "3b031aa421617420",
    "cairo/Cairo[slnt,wght].ttf": "667c987182391c91",
    "exo2/Exo2[wght].ttf": "205a448676a2586f",
    "tajawal/Tajawal-Medium.ttf": "1ff8bd943a261c9d",
    "tajawal/Tajawal-Bold.ttf": "0342ab6b74b6bd1b",
    "nunitosans/NunitoSans[YTLC,opsz,wdth,wght].ttf": "f934d7142fb4784b",
    "almarai/Almarai-Regular.ttf": "5b5cad33c8e59220",
    "almarai/Almarai-Bold.ttf": "06401391b5b39fbc",
    "notosans/NotoSans[wdth,wght].ttf": "bfb7bb691513f12e",
    "notokufiarabic/NotoKufiArabic[wght].ttf": "494f6b61469d7a02",
    "montserrat/Montserrat[wght].ttf": "0f7b311b2f3279e4",
    "readexpro/ReadexPro[HEXP,wght].ttf": "268bba7e1e8f3b14",
    "vazirmatn/Vazirmatn[wght].ttf": "696249a2c74b39ff",
    "amiri/Amiri-Regular.ttf": "ab391c4147d054c4",
    "amiri/Amiri-Bold.ttf": "cfccb794268e7d57",
    "ebgaramond/EBGaramond[wght].ttf": "ef9512f92f6d579e",
}


def source(work, path):
    file = os.path.join(work, path.replace("/", "_"))
    if not os.path.exists(file):
        urllib.request.urlretrieve(SOURCE + urllib.request.pathname2url(path), file)
    with open(file, "rb") as data:
        if not sha256(data.read()).hexdigest().startswith(SEEN[path]):
            print(path, "has changed since")
    return TTFont(file)


def load(work, path, weight):
    font = source(work, path[weight == 700] if isinstance(path, tuple) else path)
    if "fvar" in font:
        axes = {a.axisTag: min(max(weight, a.minValue), a.maxValue) if a.axisTag == "wght" else a.defaultValue for a in font["fvar"].axes}
        font = instancer.instantiateVariableFont(font, axes, inplace=True, overlap=instancer.OverlapMode.KEEP_AND_SET_FLAGS)
    return font


def notice(font):
    return next((str(n) for n in font["name"].names if n.nameID == 0), "")


def cut(font, letters, features, scale):
    options = subset.Options(layout_features=features, hinting=False, name_IDs=[], notdef_outline=True, glyph_names=False, legacy_kern=False)
    options.drop_tables += ["DSIG", "GASP", "gasp", "meta", "STAT", "MATH", "BASE", "JSTF", "VDMX", "hdmx", "LTSH", "kern", "morx", "FFTM", "prop", "VORG", "vhea", "vmtx",
                            "TSI0", "TSI1", "TSI2", "TSI3", "TSI5"]
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=letters & set(font.getBestCmap()))
    cutter.subset(font)
    scale_upem(font, round(UPEM * scale))
    font["head"].unitsPerEm = UPEM
    return font


def build(work, name, weight):
    title, arabic, latin, arabic_size, latin_size, arabic_weight, latin_weight = FACES[name]
    bold = weight == 700
    style = "Bold" if bold else "Regular"
    a, l = load(work, arabic, weight if bold else arabic_weight), load(work, latin, weight if bold else latin_weight)
    notices = "\n".join(dict.fromkeys((notice(a), notice(l))))
    joins = ["ccmp", "isol", "init", "medi", "med2", "fina", "fin2", "fin3", "rlig", "mark", "mkmk", "kern", "curs", "locl"]
    a = cut(a, ARABIC, joins + ([] if name in PLAIN else ["calt", "liga", "rclt"]), arabic_size)
    l = cut(l, LATIN, ["ccmp", "liga", "mark", "mkmk", "kern", "locl", "calt"], latin_size)
    with tempfile.TemporaryDirectory() as there:
        parts = [os.path.join(there, n) for n in ("latin.ttf", "arabic.ttf")]
        l.save(parts[0])
        a.save(parts[1])
        font = Merger(MergeOptions(drop_tables=["name"])).merge(parts)
    names = font["name"] = newTable("name")
    names.names = []
    for i, text in {0: notices, 1: title, 2: style, 4: f"{title} {style}", 6: f"{title.replace(' ', '')}-{style}", 13: "SIL Open Font License 1.1", 14: "https://openfontlicense.org"}.items():
        names.setName(text, i, 3, 1, 0x409)
    line, os2 = font["hhea"], font["OS/2"]
    line.ascent, line.descent, line.lineGap = ASCENT, -DESCENT, 0
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = ASCENT, -DESCENT, 0
    os2.usWinAscent, os2.usWinDescent = ASCENT, DESCENT
    os2.usWeightClass, os2.fsType = weight, 0
    os2.fsSelection = (os2.fsSelection & ~0b1100001) | (0x20 if bold else 0x40)
    font["head"].macStyle = int(bold)
    font["post"].formatType = 3.0
    path = os.path.join(OUT, f"{name}_{style.lower()}.ttf")
    font.save(path)
    # The first and the last line of a text get their room from here; a few stacked marks may reach past it.
    font = TTFont(path, recalcBBoxes=False)
    font["head"].yMax, font["head"].yMin = ASCENT + 40, -DESCENT - 30
    font.save(path)
    print(os.path.basename(path), os.path.getsize(path), "bytes")


if __name__ == "__main__":
    os.makedirs(sys.argv[1], exist_ok=True)
    for face in sys.argv[2:] or FACES:
        for thickness in (400, 700):
            build(sys.argv[1], face, thickness)
