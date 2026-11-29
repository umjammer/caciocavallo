/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import net.java.openjdk.awt.peer.terminal.render.BlockEncoder;
import net.java.openjdk.awt.peer.terminal.render.KittyEncoder;
import net.java.openjdk.awt.peer.terminal.render.SixelEncoder;
import net.java.openjdk.awt.peer.terminal.render.Tile;
import net.java.openjdk.awt.peer.terminal.render.TileRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


class EncoderTest {

    static BufferedImage picture(int w, int h) {
        BufferedImage fb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = fb.createGraphics();
        g.setColor(new Color(0x336699));
        g.fillRect(0, 0, w, h);
        g.setColor(Color.ORANGE);
        g.fillOval(10, 10, w / 2, h / 2);
        g.setColor(Color.WHITE);
        g.drawString("cacio", w / 3, h - 20);
        g.dispose();
        return fb;
    }

    /** the kitty tiles, decoded by the virtual terminal, are the framebuffer */
    @Test
    void kittyRoundTrip() throws Exception {
        VirtualTerminal vt = new VirtualTerminal(40, 12, 8, 16);
        BufferedImage fb = picture(320, 192);
        TerminalGeometry g = TerminalGeometry.fit(40, 12, 12, 8, 16, 320, 192);
        assertTrue(g.isOneToOne());
        TileRenderer r = new TileRenderer(fb, new KittyEncoder(), () -> g, vt.screen()::write, 16, 8, 30);
        r.renderOnce();
        BufferedImage shown = vt.snapshot();
        for (int y = 0; y < 192; y++) {
            for (int x = 0; x < 320; x++) {
                assertEquals(fb.getRGB(x, y), shown.getRGB(x, y), x + "," + y);
            }
        }
        // 40x12 cells in 16x8 tiles: 3 x 2
        assertEquals(6, vt.images());

        // nothing changed, nothing sent
        r.renderOnce();
        assertEquals(6, vt.images());

        // one pixel changes one tile
        fb.setRGB(200, 150, 0xff0000);
        r.renderOnce();
        assertEquals(7, vt.images());
        assertEquals(0xffff0000, vt.snapshot().getRGB(200, 150));
    }

    @Test
    void sixelLooksLikeSixel() throws Exception {
        BufferedImage fb = picture(64, 32);
        TerminalGeometry g = TerminalGeometry.fit(8, 3, 2, 8, 16, 64, 32);
        int[] px = ((java.awt.image.DataBufferInt) fb.getRaster().getDataBuffer()).getData();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new SixelEncoder().encode(new Tile(0, 0, 0, 8, 2, new java.awt.Rectangle(0, 0, 64, 32)), px, 64, g, out);
        String s = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(s.startsWith("\033[1;1H\033P0;1;0q\"1;1;64;32#0;2;"), s);
        assertTrue(s.endsWith("-\033\\"));
        // 32 rows are 6 bands
        assertEquals(6, s.chars().filter(c -> c == '-').count());
    }

    @Test
    void blocks() throws Exception {
        BufferedImage fb = picture(80, 48);
        TerminalGeometry g = TerminalGeometry.stretch(10, 3, 3, 8, 16, 80, 48);
        int[] px = ((java.awt.image.DataBufferInt) fb.getRaster().getDataBuffer()).getData();
        BlockEncoder e = new BlockEncoder();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        e.reset(g, out);
        Tile all = new Tile(0, 0, 0, 10, 3, new java.awt.Rectangle(0, 0, 80, 48));
        e.encode(all, px, 80, g, out);
        String s = out.toString(StandardCharsets.UTF_8);
        assertEquals(30, s.chars().filter(c -> c == '▀').count());
        // the second time only what changed
        out.reset();
        e.encode(all, px, 80, g, out);
        assertEquals(0, out.toString(StandardCharsets.UTF_8).chars().filter(c -> c == '▀').count());
    }

    @Test
    void geometryMapsMouse() {
        TerminalGeometry g = TerminalGeometry.fit(100, 40, 40, 10, 20, 500, 400);
        // half size: two terminal pixels per screen pixel
        assertEquals(2.0, g.scale(), 1e-9);
        assertEquals(new java.awt.Point(50, 25), g.toScreen(100, 50, true));
        assertEquals(new java.awt.Point(7, 15), g.toScreen(1, 1, false));
        assertEquals(100, g.displayColumns());
        assertEquals(40, g.displayRows());
    }
}
