/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;


/**
 * Turns what a terminal sends into keys, mouse events and query replies.
 * <p>
 * Everything comes through the one byte stream: typed text, xterm style
 * function keys, SGR mouse reports (cell or, with mode 1016, pixel
 * coordinates), bracketed paste, and the answers to the queries
 * {@link TerminalSession} sends at startup. Bytes are fed in as they arrive;
 * a sequence split over two reads is kept until the rest shows up. A lone
 * {@code ESC} is ambiguous until nothing follows it for a moment, which is
 * what {@link #idle()} is for.
 * <p>
 * Not thread safe, one reader thread feeds it.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class InputDecoder {

    /** what the decoder found */
    public interface Listener {

        /** a key went down and came up again, {@code keyChar} is {@link KeyEvent#CHAR_UNDEFINED} for action keys */
        void key(int keyCode, char keyChar, int modifiers);

        /**
         * @param kind one of {@link #PRESS}, {@link #RELEASE}, {@link #MOVE}, {@link #DRAG}
         * @param button 1 left, 2 middle, 3 right, 0 none
         * @param x 0 based, cells or pixels as {@code pixels} says
         * @param modifiers AWT extended key modifiers, without buttons
         */
        void mouse(int kind, int button, int x, int y, boolean pixels, int modifiers);

        /** @param rotation negative up (away from the user), positive down */
        void wheel(int rotation, int x, int y, boolean pixels, int modifiers);

        /** text arrived as a bracketed paste */
        default void paste(String text) {
        }

        /** {@code CSI 4 ; height ; width t}: the text area in pixels */
        default void textAreaPixels(int width, int height) {
        }

        /** {@code CSI 6 ; height ; width t}: one cell in pixels */
        default void cellPixels(int width, int height) {
        }

        /** {@code CSI ? mode ; value $ y}: the answer to DECRQM */
        default void privateMode(int mode, int value) {
        }

        /** {@code ESC _ G ... ESC \}: a kitty graphics protocol reply */
        default void kittyGraphics(String reply) {
        }

        /** {@code CSI ? params c}: primary device attributes */
        default void deviceAttributes(int[] params) {
        }
    }

    public static final int PRESS = 0;
    public static final int RELEASE = 1;
    public static final int MOVE = 2;
    public static final int DRAG = 3;

    private static final char UNDEF = KeyEvent.CHAR_UNDEFINED;

    /** a sequence longer than this is garbage, not something still arriving */
    private static final int MAX_SEQUENCE = 4096;

    private final Listener listener;

    private byte[] pending = new byte[256];
    private int length;

    /** inside {@code ESC [ 200 ~ ... ESC [ 201 ~} */
    private ByteArrayOutputStream paste;

    public InputDecoder(Listener listener) {
        this.listener = listener;
    }

    public void feed(byte[] bytes, int offset, int count) {
        if (length + count > pending.length) {
            byte[] grown = new byte[Math.max(pending.length * 2, length + count)];
            System.arraycopy(pending, 0, grown, 0, length);
            pending = grown;
        }
        System.arraycopy(bytes, offset, pending, length, count);
        length += count;
        drain(false);
    }

    /**
     * Nothing more arrived for a while: whatever is still pending is complete
     * as it is. That settles a lone {@code ESC} as the escape key.
     */
    public void idle() {
        if (length > 0) {
            drain(true);
        }
    }

    /** @return whether a partial sequence is waiting for more bytes */
    public boolean hasPending() {
        return length > 0;
    }

    private void drain(boolean idle) {
        int pos = 0;
        while (pos < length) {
            int used = paste != null ? parsePaste(pos) : parse(pos, idle);
            if (used == 0) {
                if (idle || length - pos > MAX_SEQUENCE) {
                    // cannot complete, drop the first byte and go on
                    used = 1;
                } else {
                    break;
                }
            }
            pos += used;
        }
        System.arraycopy(pending, pos, pending, 0, length - pos);
        length -= pos;
    }

    private static final byte[] PASTE_END = "\033[201~".getBytes(StandardCharsets.US_ASCII);

    private int parsePaste(int pos) {
        int start = pos;
        while (pos < length) {
            if (pending[pos] == 0x1b) {
                int n = Math.min(PASTE_END.length, length - pos);
                boolean match = true;
                for (int i = 0; i < n; i++) {
                    if (pending[pos + i] != PASTE_END[i]) {
                        match = false;
                        break;
                    }
                }
                if (match) {
                    if (n < PASTE_END.length) {
                        // could be the end marker, wait for the rest
                        paste.write(pending, start, pos - start);
                        return pos - start == 0 ? 0 : pos - start;
                    }
                    paste.write(pending, start, pos - start);
                    String text = paste.toString(StandardCharsets.UTF_8);
                    paste = null;
                    listener.paste(text);
                    return pos - start + PASTE_END.length;
                }
            }
            pos++;
        }
        paste.write(pending, start, pos - start);
        return pos - start;
    }

    /** @return bytes consumed, 0 if the sequence at {@code pos} is not complete yet */
    private int parse(int pos, boolean idle) {
        int b = pending[pos] & 0xff;
        if (b == 0x1b) {
            return parseEscape(pos, idle);
        }
        if (b < 0x20 || b == 0x7f) {
            control(b, 0);
            return 1;
        }
        return parseText(pos, 0);
    }

    /** one UTF-8 encoded character */
    private int parseText(int pos, int modifiers) {
        int b = pending[pos] & 0xff;
        int n = b < 0x80 ? 1 : b < 0xc0 ? 1 : b < 0xe0 ? 2 : b < 0xf0 ? 3 : 4;
        if (length - pos < n) {
            return 0;
        }
        String s = new String(pending, pos, n, StandardCharsets.UTF_8);
        for (int i = 0; i < s.length(); i++) {
            printable(s.charAt(i), modifiers);
        }
        return n;
    }

    private void printable(char c, int modifiers) {
        int vk;
        if (c >= 'a' && c <= 'z') {
            vk = KeyEvent.VK_A + (c - 'a');
        } else if (c >= 'A' && c <= 'Z') {
            vk = KeyEvent.VK_A + (c - 'A');
            modifiers |= InputEvent.SHIFT_DOWN_MASK;
        } else if (c >= '0' && c <= '9') {
            vk = KeyEvent.VK_0 + (c - '0');
        } else if (c == ' ') {
            vk = KeyEvent.VK_SPACE;
        } else {
            vk = KeyEvent.getExtendedKeyCodeForChar(c);
        }
        listener.key(vk, c, modifiers);
    }

    private void control(int b, int modifiers) {
        switch (b) {
        case 0x0d, 0x0a -> listener.key(KeyEvent.VK_ENTER, '\n', modifiers);
        case 0x09 -> listener.key(KeyEvent.VK_TAB, '\t', modifiers);
        case 0x7f, 0x08 -> listener.key(KeyEvent.VK_BACK_SPACE, '\b', modifiers);
        case 0x1b -> listener.key(KeyEvent.VK_ESCAPE, (char) 0x1b, modifiers);
        case 0x00 -> listener.key(KeyEvent.VK_SPACE, ' ', modifiers | InputEvent.CTRL_DOWN_MASK);
        case 0x1c -> listener.key(KeyEvent.VK_BACK_SLASH, (char) b, modifiers | InputEvent.CTRL_DOWN_MASK);
        case 0x1d -> listener.key(KeyEvent.VK_CLOSE_BRACKET, (char) b, modifiers | InputEvent.CTRL_DOWN_MASK);
        case 0x1e -> listener.key(KeyEvent.VK_6, (char) b, modifiers | InputEvent.CTRL_DOWN_MASK);
        case 0x1f -> listener.key(KeyEvent.VK_MINUS, (char) b, modifiers | InputEvent.CTRL_DOWN_MASK);
        default -> // ^A .. ^Z
            listener.key(KeyEvent.VK_A + (b - 1), (char) b, modifiers | InputEvent.CTRL_DOWN_MASK);
        }
    }

    private int parseEscape(int pos, boolean idle) {
        if (length - pos < 2) {
            if (idle) {
                control(0x1b, 0);
                return 1;
            }
            return 0;
        }
        int next = pending[pos + 1] & 0xff;
        switch (next) {
        case '[':
            return parseCsi(pos);
        case 'O':
            return parseSs3(pos, idle);
        case ']':
            return skipString(pos, true, null);
        case '_':
            return skipString(pos, false, this::apc);
        case 'P', '^', 'X':
            return skipString(pos, false, null);
        case 0x1b:
            // ESC ESC: the first one was the key
            control(0x1b, 0);
            return 1;
        default:
            // ESC prefix is how terminals send alt
            if (next < 0x20 || next == 0x7f) {
                control(next, InputEvent.ALT_DOWN_MASK);
                return 2;
            }
            int used = parseText(pos + 1, InputEvent.ALT_DOWN_MASK);
            return used == 0 ? 0 : used + 1;
        }
    }

    /** OSC (ended by BEL or ST), DCS, APC, PM, SOS (ended by ST) */
    private int skipString(int pos, boolean bel, java.util.function.Consumer<String> body) {
        for (int i = pos + 2; i < length; i++) {
            int b = pending[i] & 0xff;
            if (bel && b == 0x07) {
                return i + 1 - pos;
            }
            if (b == 0x1b) {
                if (i + 1 >= length) {
                    return 0;
                }
                if (pending[i + 1] == '\\') {
                    if (body != null) {
                        body.accept(new String(pending, pos + 2, i - pos - 2, StandardCharsets.ISO_8859_1));
                    }
                    return i + 2 - pos;
                }
            }
        }
        return 0;
    }

    private void apc(String s) {
        if (s.startsWith("G")) {
            listener.kittyGraphics(s.substring(1));
        }
    }

    private int parseSs3(int pos, boolean idle) {
        if (length - pos < 3) {
            if (idle) {
                // ESC O typed by hand: alt+shift+o
                listener.key(KeyEvent.VK_O, 'O', InputEvent.ALT_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
                return 2;
            }
            return 0;
        }
        int f = pending[pos + 2] & 0xff;
        if (!finalKey(f, 0)) {
            if (f == 'M') {
                listener.key(KeyEvent.VK_ENTER, '\n', 0);
            }
        }
        return 3;
    }

    private int parseCsi(int pos) {
        int i = pos + 2;
        int paramStart = i;
        while (i < length && (pending[i] & 0xff) >= 0x30 && (pending[i] & 0xff) <= 0x3f) {
            i++;
        }
        int paramEnd = i;
        while (i < length && (pending[i] & 0xff) >= 0x20 && (pending[i] & 0xff) <= 0x2f) {
            i++;
        }
        if (i >= length) {
            return 0;
        }
        int f = pending[i] & 0xff;
        if (f < 0x40 || f > 0x7e) {
            // malformed, drop the introducer
            return 2;
        }
        String params = new String(pending, paramStart, paramEnd - paramStart, StandardCharsets.US_ASCII);
        String intermediates = new String(pending, paramEnd, i - paramEnd, StandardCharsets.US_ASCII);
        csi(params, intermediates, f);
        return i + 1 - pos;
    }

    private static int[] numbers(String s) {
        if (s.isEmpty()) {
            return new int[0];
        }
        String[] parts = s.split("[;:]", -1);
        int[] n = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                n[i] = parts[i].isEmpty() ? 0 : Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                n[i] = 0;
            }
        }
        return n;
    }

    /** xterm's modifier parameter: 1 + (shift 1, alt 2, ctrl 4, meta 8) */
    static int modifiers(int param) {
        if (param <= 1) {
            return 0;
        }
        int bits = param - 1;
        int m = 0;
        if ((bits & 1) != 0) m |= InputEvent.SHIFT_DOWN_MASK;
        if ((bits & 2) != 0) m |= InputEvent.ALT_DOWN_MASK;
        if ((bits & 4) != 0) m |= InputEvent.CTRL_DOWN_MASK;
        if ((bits & 8) != 0) m |= InputEvent.META_DOWN_MASK;
        return m;
    }

    private void csi(String params, String intermediates, int f) {
        char prefix = params.isEmpty() ? 0 : params.charAt(0);
        boolean isPrivate = prefix == '<' || prefix == '>' || prefix == '?' || prefix == '=';
        int[] n = numbers(isPrivate ? params.substring(1) : params);

        if (prefix == '<' && (f == 'M' || f == 'm') && n.length >= 3) {
            sgrMouse(n[0], n[1], n[2], f == 'M');
            return;
        }
        if (prefix == '?' && f == 'y' && intermediates.equals("$") && n.length >= 2) {
            listener.privateMode(n[0], n[1]);
            return;
        }
        if (prefix == '?' && f == 'c') {
            listener.deviceAttributes(n);
            return;
        }
        if (isPrivate) {
            return;
        }
        if (f == 't' && n.length >= 3) {
            if (n[0] == 4) {
                listener.textAreaPixels(n[2], n[1]);
            } else if (n[0] == 6) {
                listener.cellPixels(n[2], n[1]);
            }
            return;
        }
        if (f == '~' && n.length >= 1) {
            if (n[0] == 200) {
                paste = new ByteArrayOutputStream();
                return;
            }
            tilde(n[0], n.length >= 2 ? modifiers(n[1]) : 0);
            return;
        }
        if (f == 'Z') {
            listener.key(KeyEvent.VK_TAB, '\t', InputEvent.SHIFT_DOWN_MASK);
            return;
        }
        if (f == 'u' && n.length >= 1) {
            csiU(n[0], n.length >= 2 ? modifiers(n[1]) : 0);
            return;
        }
        finalKey(f, n.length >= 2 ? modifiers(n[1]) : 0);
    }

    /** the keys whose sequences end in a letter, after CSI or SS3 */
    private boolean finalKey(int f, int modifiers) {
        int vk = switch (f) {
            case 'A' -> KeyEvent.VK_UP;
            case 'B' -> KeyEvent.VK_DOWN;
            case 'C' -> KeyEvent.VK_RIGHT;
            case 'D' -> KeyEvent.VK_LEFT;
            case 'H' -> KeyEvent.VK_HOME;
            case 'F' -> KeyEvent.VK_END;
            case 'P' -> KeyEvent.VK_F1;
            case 'Q' -> KeyEvent.VK_F2;
            case 'R' -> KeyEvent.VK_F3;
            case 'S' -> KeyEvent.VK_F4;
            default -> KeyEvent.VK_UNDEFINED;
        };
        if (vk == KeyEvent.VK_UNDEFINED) {
            return false;
        }
        listener.key(vk, UNDEF, modifiers);
        return true;
    }

    private void tilde(int code, int modifiers) {
        int vk = switch (code) {
            case 1, 7 -> KeyEvent.VK_HOME;
            case 2 -> KeyEvent.VK_INSERT;
            case 3 -> KeyEvent.VK_DELETE;
            case 4, 8 -> KeyEvent.VK_END;
            case 5 -> KeyEvent.VK_PAGE_UP;
            case 6 -> KeyEvent.VK_PAGE_DOWN;
            case 11 -> KeyEvent.VK_F1;
            case 12 -> KeyEvent.VK_F2;
            case 13 -> KeyEvent.VK_F3;
            case 14 -> KeyEvent.VK_F4;
            case 15 -> KeyEvent.VK_F5;
            case 17 -> KeyEvent.VK_F6;
            case 18 -> KeyEvent.VK_F7;
            case 19 -> KeyEvent.VK_F8;
            case 20 -> KeyEvent.VK_F9;
            case 21 -> KeyEvent.VK_F10;
            case 23 -> KeyEvent.VK_F11;
            case 24 -> KeyEvent.VK_F12;
            default -> KeyEvent.VK_UNDEFINED;
        };
        if (vk == KeyEvent.VK_UNDEFINED) {
            return;
        }
        listener.key(vk, code == 3 ? (char) 0x7f : UNDEF, modifiers);
    }

    /** {@code CSI code ; modifiers u}, the fixterms / kitty keyboard form */
    private void csiU(int code, int modifiers) {
        if (code == 27) {
            listener.key(KeyEvent.VK_ESCAPE, (char) 0x1b, modifiers);
        } else if (code == 13) {
            listener.key(KeyEvent.VK_ENTER, '\n', modifiers);
        } else if (code == 9) {
            listener.key(KeyEvent.VK_TAB, '\t', modifiers);
        } else if (code == 127 || code == 8) {
            listener.key(KeyEvent.VK_BACK_SPACE, '\b', modifiers);
        } else if (code >= 0x20 && code < 0x110000 && Character.isBmpCodePoint(code)) {
            char c = (char) code;
            if ((modifiers & InputEvent.CTRL_DOWN_MASK) != 0 && c >= 'a' && c <= 'z') {
                listener.key(KeyEvent.VK_A + (c - 'a'), (char) (c - 'a' + 1), modifiers);
            } else {
                printable(c, modifiers);
            }
        }
    }

    private void sgrMouse(int b, int x, int y, boolean down) {
        int modifiers = 0;
        if ((b & 4) != 0) modifiers |= InputEvent.SHIFT_DOWN_MASK;
        if ((b & 8) != 0) modifiers |= InputEvent.ALT_DOWN_MASK;
        if ((b & 16) != 0) modifiers |= InputEvent.CTRL_DOWN_MASK;
        int low = b & 3;
        // reports are 1 based
        x = Math.max(0, x - 1);
        y = Math.max(0, y - 1);
        boolean pixels = pixelReports;
        if ((b & 64) != 0) {
            if (!down) {
                return;
            }
            switch (low) {
            case 0 -> listener.wheel(-1, x, y, pixels, modifiers);
            case 1 -> listener.wheel(1, x, y, pixels, modifiers);
            // horizontal wheels: Swing scrolls sideways with shift
            case 2 -> listener.wheel(-1, x, y, pixels, modifiers | InputEvent.SHIFT_DOWN_MASK);
            default -> listener.wheel(1, x, y, pixels, modifiers | InputEvent.SHIFT_DOWN_MASK);
            }
            return;
        }
        int button = low == 3 ? 0 : low + 1;
        if ((b & 32) != 0) {
            listener.mouse(button == 0 ? MOVE : DRAG, button, x, y, pixels, modifiers);
        } else if (button != 0) {
            listener.mouse(down ? PRESS : RELEASE, button, x, y, pixels, modifiers);
        }
    }

    /** whether SGR reports carry pixels (mode 1016 is on) rather than cells */
    private volatile boolean pixelReports;

    public void setPixelReports(boolean pixelReports) {
        this.pixelReports = pixelReports;
    }
}
