/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;

import static net.java.openjdk.awt.peer.terminal.render.Encoder.ascii;


/**
 * DEC sixel graphics (xterm -ti 340, foot, mlterm, WezTerm, iTerm2, ...).
 * <p>
 * A tile of a Swing screen rarely holds more than a few dozen colours, so a
 * tile with at most 256 gets exactly those as its palette; anything busier
 * falls back to a 6x6x6 cube. The terminal cannot scale sixels, so a scaled
 * screen is resampled here.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class SixelEncoder implements Encoder {

    private static final int MAX_COLORS = 256;

    @Override
    public String name() {
        return "sixel";
    }

    @Override
    public boolean scrollsAtBottom() {
        return true;
    }

    @Override
    public void encode(Tile tile, int[] pixels, int stride, TerminalGeometry g, ByteArrayOutputStream out) {
        int sw = tile.rect().width;
        int sh = tile.rect().height;
        if (sw <= 0 || sh <= 0) {
            return;
        }
        // the tile as the terminal shows it
        int w, h;
        int[] img;
        if (g.isOneToOne()) {
            w = sw;
            h = sh;
            img = new int[w * h];
            for (int y = 0; y < h; y++) {
                System.arraycopy(pixels, (tile.rect().y + y) * stride + tile.rect().x, img, y * w, w);
            }
        } else {
            double s = g.scale();
            w = Math.max(1, (int) Math.round(sw * s));
            h = Math.max(1, (int) Math.round(sh * s));
            img = new int[w * h];
            for (int y = 0; y < h; y++) {
                int sy = tile.rect().y + Math.min(sh - 1, (int) (y / s));
                for (int x = 0; x < w; x++) {
                    int sx = tile.rect().x + Math.min(sw - 1, (int) (x / s));
                    img[y * w + x] = pixels[sy * stride + sx];
                }
            }
        }

        // palette
        Map<Integer, Integer> exact = new HashMap<>();
        for (int c : img) {
            c &= 0xffffff;
            if (!exact.containsKey(c)) {
                if (exact.size() == MAX_COLORS) {
                    exact = null;
                    break;
                }
                exact.put(c, exact.size());
            }
        }
        int[] index = new int[img.length];
        int[] palette;
        if (exact != null) {
            palette = new int[exact.size()];
            for (Map.Entry<Integer, Integer> e : exact.entrySet()) {
                palette[e.getValue()] = e.getKey();
            }
            for (int i = 0; i < img.length; i++) {
                index[i] = exact.get(img[i] & 0xffffff);
            }
        } else {
            palette = new int[216];
            for (int i = 0; i < 216; i++) {
                palette[i] = (level(i / 36) << 16) | (level(i / 6 % 6) << 8) | level(i % 6);
            }
            for (int i = 0; i < img.length; i++) {
                int c = img[i];
                index[i] = cube(c >> 16 & 0xff) * 36 + cube(c >> 8 & 0xff) * 6 + cube(c & 0xff);
            }
        }

        Encoder.moveTo(out, tile.col(), tile.row());
        // P2=1: pixels left at 0 stay as they are; raster attributes give the size
        ascii(out, "\033P0;1;0q\"1;1;" + w + ";" + h);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < palette.length; i++) {
            int c = palette[i];
            sb.append('#').append(i).append(";2;")
              .append(percent(c >> 16 & 0xff)).append(';')
              .append(percent(c >> 8 & 0xff)).append(';')
              .append(percent(c & 0xff));
        }
        ascii(out, sb.toString());

        byte[][] bits = new byte[palette.length][];
        boolean[] used = new boolean[palette.length];
        for (int band = 0; band < h; band += 6) {
            Arrays.fill(used, false);
            int rows = Math.min(6, h - band);
            for (int r = 0; r < rows; r++) {
                int o = (band + r) * w;
                for (int x = 0; x < w; x++) {
                    int ci = index[o + x];
                    if (!used[ci]) {
                        used[ci] = true;
                        if (bits[ci] == null || bits[ci].length < w) {
                            bits[ci] = new byte[w];
                        } else {
                            Arrays.fill(bits[ci], 0, w, (byte) 0);
                        }
                    }
                    bits[ci][x] |= (byte) (1 << r);
                }
            }
            sb.setLength(0);
            boolean first = true;
            for (int ci = 0; ci < palette.length; ci++) {
                if (!used[ci]) {
                    continue;
                }
                if (!first) {
                    sb.append('$');
                }
                first = false;
                sb.append('#').append(ci);
                runs(sb, bits[ci], w);
            }
            sb.append('-');
            ascii(out, sb.toString());
        }
        ascii(out, "\033\\");
    }

    /** one colour's line of sixels, run length encoded, trailing blanks dropped */
    private static void runs(StringBuilder sb, byte[] line, int w) {
        int end = w;
        while (end > 0 && line[end - 1] == 0) {
            end--;
        }
        int x = 0;
        while (x < end) {
            byte v = line[x];
            int n = 1;
            while (x + n < end && line[x + n] == v) {
                n++;
            }
            char ch = (char) (63 + v);
            if (n > 3) {
                sb.append('!').append(n).append(ch);
            } else {
                for (int i = 0; i < n; i++) {
                    sb.append(ch);
                }
            }
            x += n;
        }
    }

    private static int cube(int v) {
        return (v * 5 + 127) / 255;
    }

    private static int level(int i) {
        return i * 51;
    }

    private static int percent(int v) {
        return (v * 100 + 127) / 255;
    }
}
