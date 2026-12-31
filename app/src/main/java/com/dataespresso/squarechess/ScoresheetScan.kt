package com.dataespresso.squarechess

/** One box as scanned: where it is on its page, its ink and what the recogniser made of it. */
class ScannedBox(val page: Int, val box: SheetBox, val reading: CellReading)

/** Scanned pages: all boxes in the order of the game, ready to decode. */
class ScoresheetScan(val pages: List<SheetPage>, val boxes: List<ScannedBox>) {
    val readings: List<CellReading> get() = boxes.map { it.reading }

    companion object {
        /** A box with less ink than this (in rows' height squared) is empty. */
        private const val EMPTY_INK = 0.02f

        /**
         * Finds and reads the boxes on [photos] (grey, 0..255), pages in the order given; a game goes on
         * from one page to the next.
         */
        fun read(photos: List<GreyImage>, reader: ScoresheetReader, progress: (Float) -> Unit = {}): ScoresheetScan {
            val pages = ArrayList<SheetPage>(); val boxes = ArrayList<ScannedBox>()
            photos.forEachIndexed { p, photo ->
                // A sheet photographed sideways or upside down: try it turned (a quarter, a half, three quarters).
                var turned = photo
                var page = ScoresheetImage.findBoxes(turned)
                repeat(3) {
                    if (page.boxes.isNotEmpty()) return@repeat
                    turned = ScoresheetImage.rotateQuarter(turned)
                    page = ScoresheetImage.findBoxes(turned)
                }
                pages += page
                progress((p + 0.3f) / photos.size)
                page.boxes.forEachIndexed { k, box ->
                    val tiny = box.amount < EMPTY_INK * page.rowHeight * page.rowHeight
                    val reading = if (tiny) TextReading(emptyList())
                        else CtcReading(reader.read(ScoresheetImage.normalise(box.ink)))
                    boxes += ScannedBox(p, box, reading)
                    progress((p + 0.3f + 0.7f * (k + 1) / page.boxes.size) / photos.size)
                }
            }
            return ScoresheetScan(pages, boxes)
        }
    }
}
