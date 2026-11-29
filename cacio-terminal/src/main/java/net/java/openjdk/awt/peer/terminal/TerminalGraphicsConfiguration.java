/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.Rectangle;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.image.ColorModel;
import java.awt.image.DirectColorModel;

import com.github.caciocavallosilano.cacio.peer.managed.FullScreenWindowFactory;


/**
 * Graphics configuration of the terminal screen. Volatile images stay in
 * software (the JDK's buffered image fallback): Java2D does all the pixels and
 * the terminal only ever gets finished tiles.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
class TerminalGraphicsConfiguration extends GraphicsConfiguration {

    private static final ColorModel OPAQUE = new DirectColorModel(24, 0x00ff0000, 0x0000ff00, 0x000000ff);

    private final TerminalGraphicsDevice device;

    TerminalGraphicsConfiguration(TerminalGraphicsDevice device) {
        this.device = device;
    }

    @Override
    public GraphicsDevice getDevice() {
        return device;
    }

    @Override
    public ColorModel getColorModel() {
        return OPAQUE;
    }

    @Override
    public ColorModel getColorModel(int transparency) {
        return transparency == Transparency.OPAQUE ? OPAQUE : ColorModel.getRGBdefault();
    }

    @Override
    public AffineTransform getDefaultTransform() {
        return new AffineTransform();
    }

    @Override
    public AffineTransform getNormalizingTransform() {
        return new AffineTransform();
    }

    @Override
    public Rectangle getBounds() {
        return new Rectangle(FullScreenWindowFactory.getScreenDimension());
    }
}
