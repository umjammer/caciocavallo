/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.GraphicsEnvironment;


/**
 * Delegation target for the redefined
 * {@link GraphicsEnvironment#getLocalGraphicsEnvironment()}.
 * <p>
 * Injected into the bootstrap classloader, where {@code GraphicsEnvironment}
 * lives, so it must not reference anything outside the JDK. The environment
 * itself stays on the application classpath and is handed over with
 * {@link #setLocalGraphicsEnvironment}.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalInterceptor {

    private static GraphicsEnvironment localEnv;

    public static void setLocalGraphicsEnvironment(GraphicsEnvironment env) {
        localEnv = env;
    }

    public static GraphicsEnvironment intercept() {
        return localEnv;
    }
}
