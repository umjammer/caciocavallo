/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

import org.jline.terminal.Size;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;


/**
 * Just enough of a kitty-like terminal emulator to run the toolkit against
 * in a test: it answers the startup queries, shows kitty graphics on a canvas
 * and sends mouse and keyboard input the way a terminal does.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class VirtualTerminal {

    final int columns, rows, cellWidth, cellHeight;
    private final BufferedImage canvas;

    /** what the "keyboard" sends to the application */
    private final QueueInputStream keyboard = new QueueInputStream();
    /** what the application sends to the "screen" */
    private final OutputStream screen = new OutputStream() {
        @Override
        public void write(int b) {
            parse((byte) b);
        }

        @Override
        public void write(byte[] b, int off, int len) {
            for (int i = 0; i < len; i++) {
                parse(b[off + i]);
            }
        }
    };

    private volatile boolean pixelMouse;
    private volatile String pointer = "default";
    private volatile long images;
    private volatile long lastImageTime;

    public VirtualTerminal(int columns, int rows, int cellWidth, int cellHeight) {
        this.columns = columns;
        this.rows = rows;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        canvas = new BufferedImage(columns * cellWidth, rows * cellHeight, BufferedImage.TYPE_INT_RGB);
    }

    public Terminal jline() throws IOException {
        return TerminalBuilder.builder()
                .system(false)
                .streams(keyboard, screen)
                .type("xterm-256color")
                .size(new Size(columns, rows))
                .encoding(StandardCharsets.UTF_8)
                .build();
    }

    /** where the application's output goes, for feeding it directly */
    public OutputStream screen() {
        return screen;
    }

    /** a copy of what is on the screen */
    public synchronized BufferedImage snapshot() {
        BufferedImage copy = new BufferedImage(canvas.getWidth(), canvas.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(canvas, 0, 0, null);
        g.dispose();
        return copy;
    }

    public long images() {
        return images;
    }

    /** milliseconds since an image last arrived */
    public long quietFor() {
        return lastImageTime == 0 ? 0 : System.currentTimeMillis() - lastImageTime;
    }

    public boolean isPixelMouse() {
        return pixelMouse;
    }

    public String pointer() {
        return pointer;
    }

    // ---- input

    public void send(String s) {
        keyboard.add(s.getBytes(StandardCharsets.UTF_8));
    }

    /** SGR mouse, in terminal pixels when the application turned on 1016, in cells otherwise */
    private String at(int px, int py) {
        int x = pixelMouse ? px : px / cellWidth;
        int y = pixelMouse ? py : py / cellHeight;
        return (x + 1) + ";" + (y + 1);
    }

    public void move(int px, int py) {
        send("\033[<35;" + at(px, py) + "M");
    }

    public void press(int px, int py) {
        send("\033[<0;" + at(px, py) + "M");
    }

    public void release(int px, int py) {
        send("\033[<0;" + at(px, py) + "m");
    }

    public void drag(int px, int py) {
        send("\033[<32;" + at(px, py) + "M");
    }

    public void click(int px, int py) {
        move(px, py);
        press(px, py);
        release(px, py);
    }

    // ---- output

    private enum State { GROUND, ESC, CSI, STRING, STRING_ESC }

    private State state = State.GROUND;
    private final StringBuilder seq = new StringBuilder();
    private char stringKind;
    private int cursorCol, cursorRow;

    /** a kitty image being received in chunks */
    private Map<String, String> pendingControl;
    private ByteArrayOutputStream pendingData;
    private int pendingCol, pendingRow;

    private synchronized void parse(byte b) {
        char c = (char) (b & 0xff);
        switch (state) {
        case GROUND -> {
            if (c == 0x1b) {
                state = State.ESC;
            }
        }
        case ESC -> {
            seq.setLength(0);
            switch (c) {
            case '[' -> state = State.CSI;
            case ']', '_', 'P', '^', 'X' -> {
                stringKind = c;
                state = State.STRING;
            }
            default -> state = State.GROUND;
            }
        }
        case CSI -> {
            if (c >= 0x40 && c <= 0x7e) {
                csi(seq.toString(), c);
                state = State.GROUND;
            } else {
                seq.append(c);
            }
        }
        case STRING -> {
            if (c == 0x07 && stringKind == ']') {
                string(stringKind, seq.toString());
                state = State.GROUND;
            } else if (c == 0x1b) {
                state = State.STRING_ESC;
            } else {
                seq.append(c);
            }
        }
        case STRING_ESC -> {
            if (c == '\\') {
                string(stringKind, seq.toString());
                state = State.GROUND;
            } else {
                seq.append((char) 0x1b).append(c);
                state = State.STRING;
            }
        }
        }
    }

    private void csi(String params, char f) {
        switch (f) {
        case 'H' -> {
            String[] p = params.split(";");
            cursorRow = p.length > 0 && !p[0].isEmpty() ? Integer.parseInt(p[0]) - 1 : 0;
            cursorCol = p.length > 1 && !p[1].isEmpty() ? Integer.parseInt(p[1]) - 1 : 0;
        }
        case 't' -> {
            if (params.equals("14")) {
                send("\033[4;" + rows * cellHeight + ";" + columns * cellWidth + "t");
            } else if (params.equals("16")) {
                send("\033[6;" + cellHeight + ";" + cellWidth + "t");
            }
        }
        case 'p' -> {
            if (params.equals("?1016$")) {
                send("\033[?1016;2$y");
            }
        }
        case 'c' -> {
            if (params.isEmpty() || params.equals("0")) {
                send("\033[?62;22c");
            }
        }
        case 'h', 'l' -> {
            for (String p : params.replace("?", "").split(";")) {
                if (p.equals("1016") && params.startsWith("?")) {
                    pixelMouse = f == 'h';
                }
            }
        }
        default -> {
        }
        }
    }

    private void string(char kind, String body) {
        if (kind == ']' && body.startsWith("22;")) {
            pointer = body.substring(3);
        } else if (kind == '_' && body.startsWith("G")) {
            kitty(body.substring(1));
        }
    }

    private void kitty(String body) {
        int semi = body.indexOf(';');
        String control = semi < 0 ? body : body.substring(0, semi);
        String payload = semi < 0 ? "" : body.substring(semi + 1);
        Map<String, String> keys = new HashMap<>();
        for (String kv : control.split(",")) {
            int eq = kv.indexOf('=');
            if (eq > 0) {
                keys.put(kv.substring(0, eq), kv.substring(eq + 1));
            }
        }
        if ("q".equals(keys.get("a"))) {
            send("\033_Gi=" + keys.get("i") + ";OK\033\\");
            return;
        }
        if ("d".equals(keys.get("a"))) {
            return;
        }
        if (pendingControl == null) {
            pendingControl = keys;
            pendingData = new ByteArrayOutputStream();
            pendingCol = cursorCol;
            pendingRow = cursorRow;
        }
        pendingData.writeBytes(payload.getBytes(StandardCharsets.ISO_8859_1));
        if ("1".equals(keys.get("m"))) {
            return;
        }
        Map<String, String> k = pendingControl;
        byte[] data = Base64.getDecoder().decode(pendingData.toByteArray());
        pendingControl = null;
        pendingData = null;
        if ("z".equals(k.get("o"))) {
            data = inflate(data);
        }
        int w = Integer.parseInt(k.get("s"));
        int h = Integer.parseInt(k.get("v"));
        if (!"24".equals(k.get("f")) || data.length != w * h * 3) {
            throw new IllegalStateException("unexpected kitty image " + k + ", " + data.length + " bytes");
        }
        int x0 = pendingCol * cellWidth, y0 = pendingRow * cellHeight;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int o = (y * w + x) * 3;
                int rgb = (data[o] & 0xff) << 16 | (data[o + 1] & 0xff) << 8 | (data[o + 2] & 0xff);
                if (x0 + x < canvas.getWidth() && y0 + y < canvas.getHeight()) {
                    canvas.setRGB(x0 + x, y0 + y, rgb);
                }
            }
        }
        images++;
        lastImageTime = System.currentTimeMillis();
    }

    private static byte[] inflate(byte[] data) {
        Inflater inflater = new Inflater();
        inflater.setInput(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0 && inflater.needsInput()) {
                    break;
                }
                out.write(buf, 0, n);
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        } finally {
            inflater.end();
        }
        return out.toByteArray();
    }

    /** an input stream that is written to by whoever, without a pipe's "write end dead" */
    static class QueueInputStream extends InputStream {

        private final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        private byte[] current = new byte[0];
        private int pos;

        void add(byte[] bytes) {
            queue.add(bytes);
        }

        @Override
        public int read() throws IOException {
            byte[] b = new byte[1];
            return read(b, 0, 1) < 0 ? -1 : b[0] & 0xff;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            try {
                while (pos >= current.length) {
                    current = queue.take();
                    pos = 0;
                }
            } catch (InterruptedException e) {
                throw new java.io.InterruptedIOException();
            }
            int n = Math.min(len, current.length - pos);
            System.arraycopy(current, pos, b, off, n);
            pos += n;
            return n;
        }

        @Override
        public int available() {
            return current.length - pos;
        }
    }
}
