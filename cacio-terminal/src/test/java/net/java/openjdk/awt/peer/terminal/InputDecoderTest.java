/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;


class InputDecoderTest {

    final List<String> events = new ArrayList<>();

    /** the VK_ constant's name without the prefix, locale independent unlike getKeyText */
    static String vk(int code) {
        for (java.lang.reflect.Field f : KeyEvent.class.getFields()) {
            try {
                if (f.getName().startsWith("VK_") && f.getType() == int.class && f.getInt(null) == code) {
                    return f.getName().substring(3);
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return "0x" + Integer.toHexString(code);
    }

    final InputDecoder decoder = new InputDecoder(new InputDecoder.Listener() {
        @Override
        public void key(int keyCode, char keyChar, int modifiers) {
            events.add("key " + vk(keyCode) + " " + (int) keyChar + " " + modifiers);
        }

        @Override
        public void mouse(int kind, int button, int x, int y, boolean pixels, int modifiers) {
            events.add("mouse " + kind + " " + button + " " + x + "," + y + " " + modifiers);
        }

        @Override
        public void wheel(int rotation, int x, int y, boolean pixels, int modifiers) {
            events.add("wheel " + rotation + " " + x + "," + y);
        }

        @Override
        public void paste(String text) {
            events.add("paste " + text);
        }

        @Override
        public void cellPixels(int width, int height) {
            events.add("cell " + width + "x" + height);
        }

        @Override
        public void privateMode(int mode, int value) {
            events.add("mode " + mode + "=" + value);
        }

        @Override
        public void kittyGraphics(String reply) {
            events.add("kitty " + reply);
        }

        @Override
        public void deviceAttributes(int[] params) {
            events.add("da " + params.length);
        }
    });

    void feed(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        decoder.feed(b, 0, b.length);
    }

    @Test
    void text() {
        feed("aZ1あ");
        assertEquals(List.of(
                "key A 97 0",
                "key Z 90 " + InputEvent.SHIFT_DOWN_MASK,
                "key 1 49 0",
                "key " + vk(KeyEvent.getExtendedKeyCodeForChar('あ')) + " " + (int) 'あ' + " 0"), events);
    }

    @Test
    void splitUtf8() {
        byte[] b = "あ".getBytes(StandardCharsets.UTF_8);
        decoder.feed(b, 0, 1);
        decoder.feed(b, 1, 2);
        assertEquals(1, events.size());
    }

    @Test
    void controlsAndKeys() {
        feed("\r\t\u007f\u0001\033[A\033[1;5C\033[3~\033OP\033[15;2~\033[Z");
        assertEquals(List.of(
                "key ENTER 10 0",
                "key TAB 9 0",
                "key BACK_SPACE 8 0",
                "key A 1 " + InputEvent.CTRL_DOWN_MASK,
                "key UP 65535 0",
                "key RIGHT 65535 " + InputEvent.CTRL_DOWN_MASK,
                "key DELETE 127 0",
                "key F1 65535 0",
                "key F5 65535 " + InputEvent.SHIFT_DOWN_MASK,
                "key TAB 9 " + InputEvent.SHIFT_DOWN_MASK), events);
    }

    @Test
    void loneEscapeNeedsIdle() {
        feed("\033");
        assertTrue(events.isEmpty());
        decoder.idle();
        assertEquals(List.of("key ESCAPE 27 0"), events);
    }

    @Test
    void altLetter() {
        feed("\033x");
        assertEquals(List.of("key X 120 " + InputEvent.ALT_DOWN_MASK), events);
    }

    @Test
    void sgrMouse() {
        feed("\033[<0;10;5M\033[<32;11;5M\033[<0;11;5m\033[<35;1;1M\033[<65;3;3M\033[<18;2;2M");
        assertEquals(List.of(
                "mouse 0 1 9,4 0",
                "mouse 3 1 10,4 0",
                "mouse 1 1 10,4 0",
                "mouse 2 0 0,0 0",
                "wheel 1 2,2",
                "mouse 0 3 1,1 " + InputEvent.CTRL_DOWN_MASK), events);
    }

    @Test
    void splitSequence() {
        feed("\033[<0;1");
        assertTrue(events.isEmpty());
        feed("0;5M");
        assertEquals(List.of("mouse 0 1 9,4 0"), events);
    }

    @Test
    void replies() {
        feed("\033[6;16;8t\033[?1016;2$y\033_Gi=31;OK\033\\\033[?62;4;22c");
        assertEquals(List.of("cell 8x16", "mode 1016=2", "kitty i=31;OK", "da 3"), events);
    }

    @Test
    void bracketedPaste() {
        feed("\033[200~hello\033[");
        feed("A world\033[201~x");
        assertEquals(List.of("paste hello\033[A world", "key X 120 0"), events);
    }

    @Test
    void oscIsSkipped() {
        feed("\033]11;rgb:0000/0000/0000\007q");
        assertEquals(List.of("key Q 113 0"), events);
    }
}
