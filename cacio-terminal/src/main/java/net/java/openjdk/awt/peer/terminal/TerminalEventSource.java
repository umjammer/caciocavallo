/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.event.MouseEvent;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import com.github.caciocavallosilano.cacio.peer.CacioEventSource;
import com.github.caciocavallosilano.cacio.peer.managed.EventData;


/**
 * The queue between the terminal's input thread and cacio's event pump. Only
 * primary events go in (press, release, click, motion, wheel, keys); cacio's
 * window container works out enter, exit and focus from them.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalEventSource implements CacioEventSource {

    private final BlockingQueue<EventData> queue = new LinkedBlockingQueue<>();
    private final TerminalScreen screen;

    TerminalEventSource(TerminalScreen screen) {
        this.screen = screen;
    }

    @Override
    public EventData getNextEvent() throws InterruptedException {
        return queue.take();
    }

    public void postEvent(EventData ev) {
        queue.offer(ev);
    }

    /**
     * @param modifiers extended modifiers, the buttons included
     */
    public void postMouseEvent(int id, int x, int y, int modifiers, int clickCount, boolean popup) {
        EventData ev = new EventData();
        ev.setId(id);
        ev.setSource(screen);
        ev.setTime(System.currentTimeMillis());
        ev.setModifiers(modifiers);
        ev.setX(x);
        ev.setY(y);
        ev.setClickCount(clickCount);
        ev.setPopup(popup);
        postEvent(ev);
    }

    public void postWheelEvent(int x, int y, int modifiers, boolean up) {
        EventData ev = new EventData();
        ev.setId(MouseEvent.MOUSE_WHEEL);
        ev.setSource(screen);
        ev.setTime(System.currentTimeMillis());
        ev.setModifiers(modifiers);
        ev.setX(x);
        ev.setY(y);
        // EventData reads button 4 as a rotation up
        ev.setButton(up ? 4 : 5);
        postEvent(ev);
    }

    public void postKeyEvent(int id, int keyCode, char keyChar, int modifiers) {
        EventData ev = new EventData();
        ev.setId(id);
        ev.setSource(screen);
        ev.setTime(System.currentTimeMillis());
        ev.setModifiers(modifiers);
        ev.setKeyCode(keyCode);
        ev.setKeyChar(keyChar);
        postEvent(ev);
    }
}
