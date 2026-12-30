"""Regenerate the Android piece PNGs from the SVG sources in app/src/main/assets/pieces.

- chessnut/: the pinned, unmodified Chessnut pieces (piece_wk.png …)
- buddy/, buddy-eink/, food/, food-eink/: the Buddy and the bananas vs pancakes pieces (private artwork, not open source), rendered into the
  private folder next to them when it is present (see app/build.gradle.kts, privateArt)

Requires Python and CairoSVG (tested with CairoSVG 2.9.1).
"""
from pathlib import Path

import cairosvg

root = Path(__file__).resolve().parents[1]
pieces = root / "app/src/main/assets/pieces"
output = root / "app/src/main/res/drawable-nodpi"
output.mkdir(parents=True, exist_ok=True)
private = root.parent.parent / "squarechess-web" / "private" / "android"
SETS = {"chessnut": (pieces, output, "piece_{}")}
if private.is_dir():
    for folder, pattern in (("buddy", "piece_buddy_{}"), ("buddy-eink", "piece_buddy_eink_{}"),
                            ("food", "piece_food_{}"), ("food-eink", "piece_food_eink_{}")):
        SETS[folder] = (private / "assets/pieces", private / "res/drawable-nodpi", pattern)
for folder, (pieces, output, pattern) in SETS.items():
    for side in "wb":
        for kind in "KQRBNP":
            name = side + kind
            cairosvg.svg2png(
                url=str(pieces / folder / f"{name}.svg"),
                write_to=str(output / (pattern.format(name.lower()) + ".png")),
                output_width=256,
                output_height=256,
            )
