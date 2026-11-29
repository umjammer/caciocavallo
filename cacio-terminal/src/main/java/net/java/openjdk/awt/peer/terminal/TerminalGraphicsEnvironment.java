/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.GraphicsDevice;

import sun.java2d.SunGraphicsEnvironment;


/**
 * The one screen there is: the terminal.
 * <p>
 * Lives on the application classpath; only {@link TerminalInterceptor} goes
 * into the bootstrap classloader, see {@link TerminalToolkitInstaller}.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalGraphicsEnvironment extends SunGraphicsEnvironment {

    @Override
    protected int getNumScreens() {
        return 1;
    }

    @Override
    protected GraphicsDevice makeScreenDevice(int screennum) {
        return new TerminalGraphicsDevice();
    }

    @Override
    public boolean isDisplayLocal() {
        return true;
    }
}
