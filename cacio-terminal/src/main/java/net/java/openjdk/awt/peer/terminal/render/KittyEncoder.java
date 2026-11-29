/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.zip.Deflater;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;

import static net.java.openjdk.awt.peer.terminal.render.Encoder.ascii;


/**
 * The kitty graphics protocol (kitty, ghostty, WezTerm, recent iTerm2...).
 * <p>
 * Every tile is an image of its own with a fixed id and placement id, so
 * sending a tile again replaces what was there instead of piling images up in
 * the terminal. Pixels go as zlib compressed 24 bit RGB, which is far cheaper
 * to make than PNG, in the 4096 byte chunks the protocol asks for. The cursor
 * stays put ({@code C=1}), so nothing ever scrolls.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class KittyEncoder implements Encoder {

    /** tile ids start here, out of the way of anything else on the terminal */
    static final int ID_BASE = 0x63_0000;

    private static final int CHUNK = 4096;

    private final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
    private byte[] rgb = new byte[0];
    private byte[] packed = new byte[0];

    @Override
    public String name() {
        return "kitty";
    }

    @Override
    public boolean scrollsAtBottom() {
        return false;
    }

    @Override
    public void reset(TerminalGeometry geometry, ByteArrayOutputStream out) {
        deleteAll(out);
    }

    @Override
    public void close(ByteArrayOutputStream out) {
        deleteAll(out);
    }

    private static void deleteAll(ByteArrayOutputStream out) {
        // every placement, and the images left without one
        ascii(out, "\033_Ga=d,d=A,q=2\033\\");
    }

    @Override
    public void encode(Tile tile, int[] pixels, int stride, TerminalGeometry g, ByteArrayOutputStream out) {
        int w = tile.rect().width;
        int h = tile.rect().height;
        if (w <= 0 || h <= 0) {
            return;
        }
        int n = w * h * 3;
        if (rgb.length < n) {
            rgb = new byte[n];
        }
        int p = 0;
        for (int y = 0; y < h; y++) {
            int o = (tile.rect().y + y) * stride + tile.rect().x;
            for (int x = 0; x < w; x++) {
                int c = pixels[o + x];
                rgb[p++] = (byte) (c >> 16);
                rgb[p++] = (byte) (c >> 8);
                rgb[p++] = (byte) c;
            }
        }
        deflater.reset();
        deflater.setInput(rgb, 0, n);
        deflater.finish();
        if (packed.length < n / 2 + 64) {
            packed = new byte[n / 2 + 64];
        }
        int size = 0;
        while (!deflater.finished()) {
            if (size == packed.length) {
                byte[] grown = new byte[packed.length * 2];
                System.arraycopy(packed, 0, grown, 0, size);
                packed = grown;
            }
            size += deflater.deflate(packed, size, packed.length - size);
        }
        byte[] data = Base64.getEncoder().encode(java.util.Arrays.copyOf(packed, size));

        Encoder.moveTo(out, tile.col(), tile.row());
        StringBuilder control = new StringBuilder();
        control.append("a=T,f=24,o=z,q=2,C=1");
        control.append(",s=").append(w).append(",v=").append(h);
        control.append(",i=").append(ID_BASE + tile.index()).append(",p=1");
        if (!g.isOneToOne()) {
            // let the terminal scale the tile onto its cells
            control.append(",c=").append(cells(w, g.pxPerColumn()));
            control.append(",r=").append(cells(h, g.pxPerRow()));
        }
        for (int off = 0; off < data.length; off += CHUNK) {
            int len = Math.min(CHUNK, data.length - off);
            boolean more = off + len < data.length;
            ascii(out, "\033_G");
            if (off == 0) {
                ascii(out, control.toString());
                ascii(out, more ? ",m=1;" : ";");
            } else {
                ascii(out, more ? "q=2,m=1;" : "q=2,m=0;");
            }
            out.write(data, off, len);
            ascii(out, "\033\\");
        }
    }

    static int cells(int px, double pxPerCell) {
        return Math.max(1, (int) Math.ceil(px / pxPerCell - 1e-6));
    }
}
