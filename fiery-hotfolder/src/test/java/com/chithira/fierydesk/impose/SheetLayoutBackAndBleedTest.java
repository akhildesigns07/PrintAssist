package com.chithira.fierydesk.impose;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Backs land behind their fronts on portrait and landscape sheets; bleed follows resized pieces. */
class SheetLayoutBackAndBleedTest {

    private static final double MM = ImposeSettings.PT_PER_MM;

    private static ImposeSettings card(double bleedMm, ImposeSettings.Mode mode, int cols, int rows) {
        return new ImposeSettings(new Preset("Card", 90, 50), bleedMm, 0, 0, false, cols, rows, false, 10, 0, 0, false, mode);
    }

    @Test
    void portraitSheetMirrorsBacksLeftRight() {
        SheetLayout layout = SheetLayout.impose(936, 1368, card(0, ImposeSettings.Mode.PIECE_SIZE, 0, 0));
        SheetLayout.Cell front = layout.front.get(0);
        SheetLayout.Cell back = layout.back(0, 0).get(0);

        assertEquals(layout.sheetW - front.x() - front.w(), back.x(), 0.01);
        assertEquals(front.y(), back.y(), 0.01);
    }

    @Test
    void landscapeSheetMirrorsBacksTopBottomAndTurnsThem() {
        SheetLayout layout = SheetLayout.impose(1368, 936, card(0, ImposeSettings.Mode.PIECE_SIZE, 0, 0));
        List<SheetLayout.Cell> backs = layout.back(0, 0);
        SheetLayout.Cell front = layout.front.get(0), back = backs.get(0);

        assertEquals(front.x(), back.x(), 0.01);
        assertEquals(layout.sheetH - front.y() - front.h(), back.y(), 0.01);
        assertEquals(180 - front.rotation(), back.rotation());
        assertEquals(layout.sheetW - front.x() - front.w(), layout.back(0, 0, BackFlip.LEFT_RIGHT).get(0).x(), 0.01,
                "LEFT_RIGHT can still be forced in the settings");
    }

    @Test
    void bleedIsResizedWithThePieces() {
        // 2 × 2 cards with 3 mm bleed fitted to a 13 × 19 sheet: pieces grow, so the bleed grows by the same factor
        SheetLayout layout = SheetLayout.impose(936, 1368, card(3, ImposeSettings.Mode.FIT_GRID, 2, 2));

        assertEquals(3 * MM * layout.scale, layout.bleed, 0.01);
    }
}
