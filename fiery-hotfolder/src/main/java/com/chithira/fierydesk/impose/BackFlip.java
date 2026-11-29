package com.chithira.fierydesk.impose;

import java.util.Locale;

/**
 * How the back side is laid out so each back lands behind its front when the sheet is turned over.
 * Two-sided jobs are printed "long edge": the sheet turns over its LONG edge, which is the vertical edge of a portrait
 * sheet but the horizontal edge of a landscape sheet.
 */
public enum BackFlip {
    /** Left↔right on portrait sheets, top↔bottom on landscape sheets (long-edge duplex). */
    AUTO,
    /** The sheet turns over its vertical edge: backs are mirrored left↔right. */
    LEFT_RIGHT,
    /** The sheet turns over its horizontal edge: backs are mirrored top↔bottom and turned 180°. */
    TOP_BOTTOM;

    /** The actual flip for a sheet of this size. */
    public BackFlip resolve(double sheetW, double sheetH) {
        if (this != AUTO) return this;
        return sheetW > sheetH ? TOP_BOTTOM : LEFT_RIGHT;
    }

    public static BackFlip parse(String text, BackFlip fallback) {
        try {
            return text == null || text.isBlank() ? fallback : valueOf(text.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
