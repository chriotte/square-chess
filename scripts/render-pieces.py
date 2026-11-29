"""Regenerate the Android piece PNGs from the SVG sources in app/src/main/assets/pieces.

- chessnut/: the pinned, unmodified Chessnut pieces (piece_wk.png …)
- buddy/: the Buddy pieces, original Square Chess artwork (piece_buddy_wk.png …)
- buddy-eink/: the Buddy pieces in black and white for e-ink (piece_buddy_eink_wk.png …)

Requires Python and CairoSVG (tested with CairoSVG 2.9.1).
"""
from pathlib import Path

import cairosvg

root = Path(__file__).resolve().parents[1]
pieces = root / "app/src/main/assets/pieces"
output = root / "app/src/main/res/drawable-nodpi"
output.mkdir(parents=True, exist_ok=True)
SETS = {"chessnut": "piece_{}", "buddy": "piece_buddy_{}", "buddy-eink": "piece_buddy_eink_{}"}
for folder, pattern in SETS.items():
    for side in "wb":
        for kind in "KQRBNP":
            name = side + kind
            cairosvg.svg2png(
                url=str(pieces / folder / f"{name}.svg"),
                write_to=str(output / (pattern.format(name.lower()) + ".png")),
                output_width=256,
                output_height=256,
            )
