/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.util.List;

import com.github.caciocavallosilano.cacio.peer.WindowClippedGraphics;
import com.github.caciocavallosilano.cacio.peer.managed.FullScreenWindowFactory;
import com.github.caciocavallosilano.cacio.peer.managed.PlatformScreen;


/**
 * The screen all windows are painted into: a plain framebuffer, which the
 * {@link net.java.openjdk.awt.peer.terminal.render.TileRenderer} copies out to
 * the terminal as it changes.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalScreen implements PlatformScreen {

    private final BufferedImage framebuffer;
    private final TerminalSession session;

    TerminalScreen(TerminalSession session) {
        this.session = session;
        Dimension d = FullScreenWindowFactory.getScreenDimension();
        framebuffer = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = framebuffer.createGraphics();
        g.setColor(FullScreenWindowFactory.getScreenBackground());
        g.fillRect(0, 0, d.width, d.height);
        g.dispose();
    }

    /** the pixels, for the renderer and the robot */
    public BufferedImage getFramebuffer() {
        return framebuffer;
    }

    @Override
    public ColorModel getColorModel() {
        return framebuffer.getColorModel();
    }

    @Override
    public GraphicsConfiguration getGraphicsConfiguration() {
        return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
    }

    @Override
    public Rectangle getBounds() {
        return new Rectangle(0, 0, framebuffer.getWidth(), framebuffer.getHeight());
    }

    @Override
    public Graphics2D getClippedGraphics(Color fg, Color bg, Font f, List<Rectangle> clipRects) {
        Graphics2D g2d = framebuffer.createGraphics();
        if (clipRects != null && !clipRects.isEmpty()) {
            Area a = new Area(getBounds());
            for (Rectangle clip : clipRects) {
                a.subtract(new Area(clip));
            }
            g2d = new WindowClippedGraphics(g2d, a);
        }
        return g2d;
    }

    @Override
    public void setCursor(Cursor cursor) {
        if (session != null) {
            session.setCursor(cursor);
        }
    }
}
