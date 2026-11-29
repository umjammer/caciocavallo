/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal.render;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.java.openjdk.awt.peer.terminal.TerminalGeometry;


/**
 * Keeps the terminal showing the screen.
 * <p>
 * A few dozen times a second the framebuffer is compared with a copy of what
 * was last sent, tile by tile, and only tiles that changed are sent again.
 * Encoders read from that copy rather than from the live framebuffer, so a
 * tile is always sent in one consistent state even while the EDT is painting
 * into it; anything painted meanwhile shows up as a difference next time.
 * A frame goes out as one write, wrapped in a synchronized update (mode 2026)
 * where the terminal supports one, so it appears at once.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TileRenderer {

    private static final Logger logger = Logger.getLogger(TileRenderer.class.getName());

    /** where a frame goes, all at once */
    public interface Sink {
        void write(byte[] frame) throws IOException;
    }

    private final int[] screen;
    private final int[] shown;
    private final int width;
    private final int height;
    private final Encoder encoder;
    private final Supplier<TerminalGeometry> geometry;
    private final Sink sink;
    private final int tileColumns;
    private final int tileRows;
    private final long frameNanos;

    private TerminalGeometry current;
    private List<Tile> tiles = List.of();
    private volatile boolean redrawAll = true;
    private volatile boolean running;
    private Thread thread;

    /** frames sent, for tests */
    private volatile long frames;

    /**
     * @param framebuffer must be {@link BufferedImage#TYPE_INT_RGB}
     */
    public TileRenderer(BufferedImage framebuffer, Encoder encoder, Supplier<TerminalGeometry> geometry, Sink sink,
                        int tileColumns, int tileRows, int fps) {
        if (framebuffer.getType() != BufferedImage.TYPE_INT_RGB) {
            throw new IllegalArgumentException("framebuffer must be TYPE_INT_RGB");
        }
        this.screen = ((DataBufferInt) framebuffer.getRaster().getDataBuffer()).getData();
        this.width = framebuffer.getWidth();
        this.height = framebuffer.getHeight();
        this.shown = new int[screen.length];
        this.encoder = encoder;
        this.geometry = geometry;
        this.sink = sink;
        this.tileColumns = tileColumns;
        this.tileRows = tileRows;
        this.frameNanos = 1_000_000_000L / Math.max(1, fps);
    }

    public Encoder getEncoder() {
        return encoder;
    }

    public long getFrames() {
        return frames;
    }

    /** sends everything again on the next frame, after the terminal lost it */
    public void redrawAll() {
        redrawAll = true;
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this::loop, "cacio-terminal-renderer");
        thread.setDaemon(true);
        thread.start();
    }

    /** stops and lets the encoder clean up, the returned bytes still have to be written */
    public synchronized byte[] stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        encoder.close(out);
        return out.toByteArray();
    }

    private void loop() {
        long next = System.nanoTime();
        while (running) {
            try {
                renderOnce();
            } catch (IOException e) {
                logger.log(Level.FINE, "terminal gone", e);
                running = false;
                break;
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "frame failed", e);
            }
            next += frameNanos;
            long wait = next - System.nanoTime();
            if (wait < 0) {
                // fell behind (a big frame on a slow terminal), do not try to catch up
                next = System.nanoTime();
            } else {
                try {
                    Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
    }

    /** compares, encodes and sends one frame; public for tests */
    public void renderOnce() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        TerminalGeometry g = geometry.get();
        boolean all = redrawAll;
        if (!g.equals(current)) {
            current = g;
            tiles = layout(g);
            ascii(out, "\033[2J");
            encoder.reset(g, out);
            all = true;
        }
        redrawAll = false;

        int sent = 0;
        for (Tile tile : tiles) {
            if (all | changed(tile.rect())) {
                copy(tile.rect());
                encoder.encode(tile, shown, width, g, out);
                sent++;
            }
        }
        if (out.size() == 0) {
            return;
        }
        ByteArrayOutputStream frame = new ByteArrayOutputStream(out.size() + 16);
        ascii(frame, "\033[?2026h");
        out.writeTo(frame);
        ascii(frame, "\033[?2026l");
        sink.write(frame.toByteArray());
        frames++;
        int n = sent;
        logger.finest(() -> "frame: " + n + " tiles, " + frame.size() + " bytes");
    }

    private List<Tile> layout(TerminalGeometry g) {
        List<Tile> list = new ArrayList<>();
        int cols = g.displayColumns();
        int rows = g.displayRows();
        int index = 0;
        for (int row = 0; row < rows; row += tileRows) {
            for (int col = 0; col < cols; col += tileColumns) {
                int c = Math.min(tileColumns, cols - col);
                int r = Math.min(tileRows, rows - row);
                Rectangle rect = g.screenRect(col, row, c, r).intersection(new Rectangle(0, 0, width, height));
                if (!rect.isEmpty()) {
                    list.add(new Tile(index++, col, row, c, r, rect));
                }
            }
        }
        return list;
    }

    private boolean changed(Rectangle r) {
        for (int y = r.y; y < r.y + r.height; y++) {
            int o = y * width + r.x;
            if (!java.util.Arrays.equals(screen, o, o + r.width, shown, o, o + r.width)) {
                return true;
            }
        }
        return false;
    }

    private void copy(Rectangle r) {
        for (int y = r.y; y < r.y + r.height; y++) {
            int o = y * width + r.x;
            System.arraycopy(screen, o, shown, o, r.width);
        }
    }

    private static void ascii(ByteArrayOutputStream out, String s) {
        Encoder.ascii(out, s);
    }
}
