"""Build the bundled Chinese fonts from pristine font files (FontTools 4.69.1).

Usage: python tools/compact_chinese_fonts.py ORIGINAL_FONT_DIR OUTPUT_DIR
The original files must match the filenames under app/src/main/res/font.
"""

import argparse
import hashlib
import json
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont


FAMILIES = {
    "source_han_serif_sc": "HT Reading Serif",
    "noto_sans_sc": "HT Reading Sans",
    "wenkai_lite": "HT Reading Kai",
}


def bundled_codepoints():
    # GB 2312 supplies 6,763 common simplified Chinese ideographs and symbols.
    characters = {
        ord(char)
        for lead in range(0xA1, 0xF8)
        for trail in range(0xA1, 0xFF)
        for char in bytes((lead, trail)).decode("gb2312", errors="ignore")
    }
    # Big5 level 1 keeps frequent traditional Chinese characters in the same face.
    characters.update(
        ord(char)
        for lead in range(0xA4, 0xC7)
        for trail in (*range(0x40, 0x7F), *range(0xA1, 0xFF))
        if lead < 0xC6 or trail <= 0x7E
        for char in bytes((lead, trail)).decode("big5", errors="ignore")
    )
    for start, end in (
        (0x20, 0x24F),  # Basic Latin and Latin extensions
        (0x300, 0x52F),  # Combining marks, Greek, and Cyrillic
        (0x1E00, 0x1EFF),
        (0x2000, 0x206F), (0x2070, 0x20CF), (0x2100, 0x22FF),
        (0x3000, 0x312F), (0x31A0, 0x31BF), (0x31F0, 0x33FF),
        (0xFE10, 0xFE4F), (0xFF00, 0xFFEF),
    ):
        characters.update(range(start, end + 1))
    return characters


def compact(source, target, family, codepoints):
    options = subset.Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    with TTFont(source, recalcTimestamp=False) as font:
        original_cmap = set(font.getBestCmap())
        subsetter = subset.Subsetter(options=options)
        subsetter.populate(unicodes=codepoints)
        subsetter.subset(font)
        names = font["name"]
        # OFL derivatives use new font family, full and PostScript names.
        compact_family = family.replace(" ", "")
        style = names.getDebugName(2) or "Regular"
        for record in names.names[:]:
            if record.nameID not in (1, 3, 4, 6, 16, 18, 20, 21, 25):
                continue
            replacements = {
                1: family, 3: f"{family}; Compact; {style}", 4: f"{family} {style}",
                6: f"{compact_family}-{style.replace(' ', '')}", 16: family,
                18: f"{family} {style}", 20: compact_family, 21: family, 25: compact_family,
            }
            names.setName(replacements[record.nameID], record.nameID, record.platformID,
                          record.platEncID, record.langID)
        if "fvar" in font:
            for instance in font["fvar"].instances:
                name_id = instance.postscriptNameID
                if name_id != 0xFFFF:
                    for record in [entry for entry in names.names if entry.nameID == name_id]:
                        names.setName(f"{compact_family}-{name_id}", name_id, record.platformID,
                                      record.platEncID, record.langID)
        font.save(target)
    with TTFont(target) as output:
        cmap = set(output.getBestCmap())
        assert original_cmap & codepoints <= cmap, f"Lost target glyphs in {target.name}"
        weight = next((axis for axis in output["fvar"].axes if axis.axisTag == "wght"), None) if "fvar" in output else None
        if target.stem in ("source_han_serif_sc", "noto_sans_sc"):
            assert weight and weight.minValue <= 400 <= 700 <= weight.maxValue
        return {
            "name": target.stem,
            "family": family,
            "bytes": target.stat().st_size,
            "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
            "mapped_characters": len(cmap),
        }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original_dir", type=Path)
    parser.add_argument("output_dir", type=Path)
    args = parser.parse_args()
    if args.original_dir.resolve() == args.output_dir.resolve():
        parser.error("Choose an output directory separate from the pristine input files")
    args.output_dir.mkdir(parents=True, exist_ok=True)
    codepoints = bundled_codepoints()
    results = []
    for name, family in FAMILIES.items():
        result = compact(args.original_dir / f"{name}.ttf", args.output_dir / f"{name}.ttf", family, codepoints)
        print(f"{name}: {result['bytes']:,} bytes, {result['mapped_characters']:,} mapped characters", flush=True)
        results.append(result)
    (args.output_dir / "compact-provenance.json").write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
