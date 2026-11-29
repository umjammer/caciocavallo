/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Point;
import java.awt.Rectangle;


/**
 * How the AWT screen lies on the terminal's cell grid.
 * <p>
 * The AWT screen is {@code screenWidth x screenHeight} pixels and fixed for the
 * life of the toolkit. It is shown from the top left cell; one cell covers
 * {@link #pxPerColumn} by {@link #pxPerRow} screen pixels. With a pixel
 * graphics protocol that is the terminal's own cell size divided by a uniform
 * scale, so nothing gets distorted; with half blocks the screen is stretched
 * over the whole grid.
 *
 * @param columns terminal width in cells
 * @param rows terminal height in cells
 * @param usableRows rows the screen may use (protocols that scroll at the bottom keep the last one free)
 * @param cellWidth one cell in terminal pixels
 * @param cellHeight one cell in terminal pixels
 * @param screenWidth the AWT screen
 * @param screenHeight the AWT screen
 * @param pxPerColumn screen pixels per cell, horizontally
 * @param pxPerRow screen pixels per cell, vertically
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public record TerminalGeometry(int columns, int rows, int usableRows,
                               int cellWidth, int cellHeight,
                               int screenWidth, int screenHeight,
                               double pxPerColumn, double pxPerRow) {

    /**
     * Shows the screen as large as it fits without distortion.
     */
    public static TerminalGeometry fit(int columns, int rows, int usableRows, int cellWidth, int cellHeight,
                                       int screenWidth, int screenHeight) {
        double scale = Math.min((double) columns * cellWidth / screenWidth,
                                (double) usableRows * cellHeight / screenHeight);
        return new TerminalGeometry(columns, rows, usableRows, cellWidth, cellHeight, screenWidth, screenHeight,
                                    cellWidth / scale, cellHeight / scale);
    }

    /**
     * Stretches the screen over every usable cell, for half blocks.
     */
    public static TerminalGeometry stretch(int columns, int rows, int usableRows, int cellWidth, int cellHeight,
                                           int screenWidth, int screenHeight) {
        return new TerminalGeometry(columns, rows, usableRows, cellWidth, cellHeight, screenWidth, screenHeight,
                                    (double) screenWidth / columns, (double) screenHeight / usableRows);
    }

    /** terminal pixels per screen pixel */
    public double scale() {
        return cellWidth / pxPerColumn;
    }

    /** whether a screen pixel is exactly one terminal pixel */
    public boolean isOneToOne() {
        return Math.abs(pxPerColumn - cellWidth) < 1e-9 && Math.abs(pxPerRow - cellHeight) < 1e-9;
    }

    /** the screen x where column {@code col} starts */
    public int screenX(int col) {
        return Math.min(screenWidth, (int) Math.floor(col * pxPerColumn + 1e-9));
    }

    /** the screen y where row {@code row} starts */
    public int screenY(int row) {
        return Math.min(screenHeight, (int) Math.floor(row * pxPerRow + 1e-9));
    }

    /** columns the screen covers, the last one maybe in part */
    public int displayColumns() {
        return Math.min(columns, (int) Math.ceil(screenWidth / pxPerColumn - 1e-9));
    }

    /** rows the screen covers, the last one maybe in part */
    public int displayRows() {
        return Math.min(usableRows, (int) Math.ceil(screenHeight / pxPerRow - 1e-9));
    }

    /** the screen pixels under a block of cells */
    public Rectangle screenRect(int col, int row, int cols, int rows) {
        int x0 = screenX(col);
        int y0 = screenY(row);
        return new Rectangle(x0, y0, screenX(col + cols) - x0, screenY(row + rows) - y0);
    }

    /** a mouse report, 0 based, in screen pixels */
    public Point toScreen(int x, int y, boolean pixels) {
        double sx, sy;
        if (pixels) {
            sx = x * pxPerColumn / cellWidth;
            sy = y * pxPerRow / cellHeight;
        } else {
            sx = (x + 0.5) * pxPerColumn;
            sy = (y + 0.5) * pxPerRow;
        }
        return new Point(clamp((int) sx, screenWidth), clamp((int) sy, screenHeight));
    }

    private static int clamp(int v, int size) {
        return Math.max(0, Math.min(size - 1, v));
    }
}
