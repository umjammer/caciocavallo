/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;


/**
 * The terminal as a raster screen.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalGraphicsDevice extends GraphicsDevice {

    /** Swing keys its back buffers on the configuration, so there is exactly one */
    private final TerminalGraphicsConfiguration config = new TerminalGraphicsConfiguration(this);

    @Override
    public int getType() {
        return TYPE_RASTER_SCREEN;
    }

    @Override
    public String getIDstring() {
        return "cacio-terminal";
    }

    @Override
    public GraphicsConfiguration[] getConfigurations() {
        return new GraphicsConfiguration[] { config };
    }

    @Override
    public GraphicsConfiguration getDefaultConfiguration() {
        return config;
    }
}
