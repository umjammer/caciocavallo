/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.peer.RobotPeer;

import com.github.caciocavallosilano.cacio.peer.managed.FullScreenWindowFactory;


/**
 * Robot on the terminal screen: reads the framebuffer, and puts its events in
 * where the terminal's would go.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
class TerminalRobotPeer implements RobotPeer {

    private final TerminalScreen screen;
    private int x, y, buttons, modifiers;

    TerminalRobotPeer(TerminalScreen screen) {
        this.screen = screen;
    }

    /** set by the session when the toolkit attaches */
    static volatile TerminalEventSource events;

    @Override
    public void mouseMove(int x, int y) {
        this.x = x;
        this.y = y;
        TerminalEventSource ev = events;
        if (ev != null) {
            ev.postMouseEvent(buttons != 0 ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_MOVED,
                              x, y, modifiers | buttons, 0, false);
        }
    }

    @Override
    public void mousePress(int buttons) {
        this.buttons |= buttons & (InputEvent.BUTTON1_DOWN_MASK | InputEvent.BUTTON2_DOWN_MASK | InputEvent.BUTTON3_DOWN_MASK);
        TerminalEventSource ev = events;
        if (ev != null) {
            ev.postMouseEvent(MouseEvent.MOUSE_PRESSED, x, y, modifiers | this.buttons, 1,
                              (buttons & InputEvent.BUTTON3_DOWN_MASK) != 0);
        }
    }

    @Override
    public void mouseRelease(int buttons) {
        int before = this.buttons;
        this.buttons &= ~buttons;
        TerminalEventSource ev = events;
        if (ev != null) {
            ev.postMouseEvent(MouseEvent.MOUSE_RELEASED, x, y, modifiers | before, 1, false);
            ev.postMouseEvent(MouseEvent.MOUSE_CLICKED, x, y, modifiers | before, 1, false);
        }
    }

    @Override
    public void mouseWheel(int wheelAmt) {
        TerminalEventSource ev = events;
        if (ev != null) {
            for (int i = 0; i < Math.abs(wheelAmt); i++) {
                ev.postWheelEvent(x, y, modifiers, wheelAmt < 0);
            }
        }
    }

    @Override
    public void keyPress(int keycode) {
        modifiers |= modifier(keycode);
        TerminalEventSource ev = events;
        if (ev != null) {
            ev.postKeyEvent(KeyEvent.KEY_PRESSED, keycode, KeyEvent.CHAR_UNDEFINED, modifiers);
        }
    }

    @Override
    public void keyRelease(int keycode) {
        TerminalEventSource ev = events;
        if (ev != null) {
            ev.postKeyEvent(KeyEvent.KEY_RELEASED, keycode, KeyEvent.CHAR_UNDEFINED, modifiers);
        }
        modifiers &= ~modifier(keycode);
    }

    private static int modifier(int keycode) {
        return switch (keycode) {
            case KeyEvent.VK_SHIFT -> InputEvent.SHIFT_DOWN_MASK;
            case KeyEvent.VK_CONTROL -> InputEvent.CTRL_DOWN_MASK;
            case KeyEvent.VK_ALT -> InputEvent.ALT_DOWN_MASK;
            case KeyEvent.VK_META -> InputEvent.META_DOWN_MASK;
            default -> 0;
        };
    }

    @Override
    public int getRGBPixel(int x, int y) {
        return screen.getFramebuffer().getRGB(x, y);
    }

    @Override
    public int[] getRGBPixels(Rectangle bounds) {
        Rectangle r = bounds.intersection(new Rectangle(FullScreenWindowFactory.getScreenDimension()));
        int[] pixels = new int[bounds.width * bounds.height];
        if (!r.isEmpty()) {
            screen.getFramebuffer().getRGB(r.x, r.y, r.width, r.height, pixels,
                                           (r.y - bounds.y) * bounds.width + (r.x - bounds.x), bounds.width);
        }
        return pixels;
    }
}
