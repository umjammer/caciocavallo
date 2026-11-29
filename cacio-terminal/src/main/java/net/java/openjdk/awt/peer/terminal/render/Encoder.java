/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;


/**
 * Puts screen pixels on the terminal in one graphics protocol.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public interface Encoder {

    /** @return the name {@code cacio.terminal.protocol} knows it by */
    String name();

    /**
     * @return whether drawing into the last row makes the terminal scroll, in
     *         which case that row is left alone
     */
    boolean scrollsAtBottom();

    /**
     * @return whether the screen is shown pixel for pixel (scaled uniformly),
     *         rather than stretched over the cell grid
     */
    default boolean isPixelProtocol() {
        return true;
    }

    /** a new geometry: forget what is on the terminal, everything gets sent again */
    default void reset(TerminalGeometry geometry, ByteArrayOutputStream out) {
    }

    /**
     * @param pixels the screen, 0xRRGGBB, {@code stride} ints per line
     */
    void encode(Tile tile, int[] pixels, int stride, TerminalGeometry geometry, ByteArrayOutputStream out) throws IOException;

    /** the terminal goes back to text: take down whatever is still showing */
    default void close(ByteArrayOutputStream out) {
    }

    /** CUP, 0 based */
    static void moveTo(ByteArrayOutputStream out, int col, int row) {
        ascii(out, "\033[" + (row + 1) + ";" + (col + 1) + "H");
    }

    static void ascii(ByteArrayOutputStream out, String s) {
        out.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }
}
