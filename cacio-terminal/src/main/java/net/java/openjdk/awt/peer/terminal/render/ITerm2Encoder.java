/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

import javax.imageio.ImageIO;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;

import static net.java.openjdk.awt.peer.terminal.render.Encoder.ascii;


/**
 * iTerm2's inline images ({@code OSC 1337 ; File=}), for iTerm2 before 3.5
 * and the terminals that copied it. Tiles go as PNG, sized in cells so the
 * terminal does the scaling.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class ITerm2Encoder implements Encoder {

    @Override
    public String name() {
        return "iterm2";
    }

    @Override
    public boolean scrollsAtBottom() {
        return true;
    }

    @Override
    public void encode(Tile tile, int[] pixels, int stride, TerminalGeometry g, ByteArrayOutputStream out) throws IOException {
        int w = tile.rect().width;
        int h = tile.rect().height;
        if (w <= 0 || h <= 0) {
            return;
        }
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, w, h, pixels, tile.rect().y * stride + tile.rect().x, stride);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        byte[] data = png.toByteArray();

        Encoder.moveTo(out, tile.col(), tile.row());
        ascii(out, "\033]1337;File=inline=1;size=" + data.length
                + ";width=" + KittyEncoder.cells(w, g.pxPerColumn())
                + ";height=" + KittyEncoder.cells(h, g.pxPerRow())
                + ";preserveAspectRatio=0;doNotMoveCursor=1:");
        out.writeBytes(Base64.getEncoder().encode(data));
        ascii(out, "\007");
    }
}
