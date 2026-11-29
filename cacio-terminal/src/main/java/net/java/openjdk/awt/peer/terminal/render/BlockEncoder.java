/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;

import static net.java.openjdk.awt.peer.terminal.render.Encoder.ascii;


/**
 * For terminals without any graphics: every cell is an upper half block
 * {@code U+2580} in 24 bit colour, its foreground the upper half of the cell
 * and its background the lower, so the screen gets two pixels per cell.
 * Coarse, but enough to find one's way around, and it works anywhere that
 * does truecolor.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class BlockEncoder implements Encoder {

    private static final byte[] UPPER_HALF = { (byte) 0xe2, (byte) 0x96, (byte) 0x80 };

    /** what each cell shows now, top << 32 | bottom, -1 for unknown */
    private long[] shown = new long[0];
    private int columns;

    @Override
    public String name() {
        return "blocks";
    }

    @Override
    public boolean scrollsAtBottom() {
        return false;
    }

    @Override
    public boolean isPixelProtocol() {
        return false;
    }

    @Override
    public void reset(TerminalGeometry g, ByteArrayOutputStream out) {
        columns = g.columns();
        shown = new long[g.columns() * g.rows()];
        Arrays.fill(shown, -1);
    }

    @Override
    public void close(ByteArrayOutputStream out) {
        ascii(out, "\033[0m");
    }

    @Override
    public void encode(Tile tile, int[] pixels, int stride, TerminalGeometry g, ByteArrayOutputStream out) {
        int lastFg = -1, lastBg = -1;
        int endCol = Math.min(tile.col() + tile.cols(), g.displayColumns());
        int endRow = Math.min(tile.row() + tile.rows(), g.displayRows());
        for (int row = tile.row(); row < endRow; row++) {
            int y0 = g.screenY(row);
            int y2 = g.screenY(row + 1);
            int y1 = Math.max(y0 + 1, (y0 + y2) / 2);
            boolean placed = false;
            for (int col = tile.col(); col < endCol; col++) {
                int x0 = g.screenX(col);
                int x1 = Math.max(x0 + 1, g.screenX(col + 1));
                int top = average(pixels, stride, x0, y0, x1, y1, g);
                int bottom = average(pixels, stride, x0, Math.min(y1, y2 - 1), x1, Math.max(y2, y1 + 1), g);
                long both = ((long) top << 32) | (bottom & 0xffffffffL);
                int at = row * columns + col;
                if (shown[at] == both) {
                    placed = false;
                    continue;
                }
                shown[at] = both;
                if (!placed) {
                    Encoder.moveTo(out, col, row);
                    placed = true;
                }
                if (top != lastFg || bottom != lastBg) {
                    ascii(out, "\033[38;2;" + (top >> 16 & 0xff) + ';' + (top >> 8 & 0xff) + ';' + (top & 0xff)
                            + ";48;2;" + (bottom >> 16 & 0xff) + ';' + (bottom >> 8 & 0xff) + ';' + (bottom & 0xff) + 'm');
                    lastFg = top;
                    lastBg = bottom;
                }
                out.writeBytes(UPPER_HALF);
            }
        }
        ascii(out, "\033[0m");
    }

    /** the mean of (at most 4x4 samples of) a screen rectangle */
    private static int average(int[] pixels, int stride, int x0, int y0, int x1, int y1, TerminalGeometry g) {
        x1 = Math.min(x1, g.screenWidth());
        y1 = Math.min(y1, g.screenHeight());
        if (x0 >= x1 || y0 >= y1) {
            return 0;
        }
        int sx = Math.max(1, (x1 - x0) / 4);
        int sy = Math.max(1, (y1 - y0) / 4);
        int r = 0, gr = 0, b = 0, n = 0;
        for (int y = y0; y < y1; y += sy) {
            int o = y * stride;
            for (int x = x0; x < x1; x += sx) {
                int c = pixels[o + x];
                r += c >> 16 & 0xff;
                gr += c >> 8 & 0xff;
                b += c & 0xff;
                n++;
            }
        }
        return (r / n) << 16 | (gr / n) << 8 | (b / n);
    }
}
