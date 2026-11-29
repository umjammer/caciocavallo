/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.java.openjdk.awt.peer.terminal.render.BlockEncoder;
import net.java.openjdk.awt.peer.terminal.render.Encoder;
import net.java.openjdk.awt.peer.terminal.render.ITerm2Encoder;
import net.java.openjdk.awt.peer.terminal.render.KittyEncoder;
import net.java.openjdk.awt.peer.terminal.render.SixelEncoder;
import net.java.openjdk.awt.peer.terminal.render.TileRenderer;
import org.jline.terminal.Attributes;
import org.jline.terminal.Size;
import org.jline.terminal.Terminal;
import org.jline.terminal.impl.TerminalGraphics;
import org.jline.terminal.impl.TerminalGraphicsManager;
import org.jline.utils.NonBlockingInputStream;


/**
 * The terminal the toolkit runs on: sets it up, finds out what it can do,
 * reads its input and puts the screen on it.
 * <p>
 * On {@link #open} the terminal goes raw, onto the alternate screen, with the
 * cursor hidden and every mouse motion reported. Then it is asked how big a
 * cell is in pixels ({@code CSI 14 t}, {@code CSI 16 t}), whether it reports
 * the mouse in pixels (DECRQM 1016), whether it speaks the kitty graphics
 * protocol (a query image), and for its device attributes, which list sixel
 * support and, coming last, say that all answers are in. Whatever it does not
 * answer is guessed. {@link #close} undoes all of it, also from a shutdown
 * hook.
 * <p>
 * System properties:
 * <dl>
 * <dt>{@code cacio.terminal.protocol}</dt><dd>{@code kitty}, {@code sixel}, {@code iterm2} or
 *     {@code blocks}; found out when not given</dd>
 * <dt>{@code cacio.terminal.screensize}</dt><dd>{@code WIDTHxHEIGHT} of the AWT screen,
 *     scaled to fit; by default the terminal's own pixel size divided by the scale</dd>
 * <dt>{@code cacio.terminal.scale}</dt><dd>terminal pixels per screen pixel, default 1
 *     (2 makes everything twice as big, e.g. on a HiDPI terminal)</dd>
 * <dt>{@code cacio.terminal.cell}</dt><dd>{@code WIDTHxHEIGHT} of a cell in pixels, for
 *     terminals that do not say</dd>
 * <dt>{@code cacio.terminal.fps}</dt><dd>frames per second at most, default 30</dd>
 * <dt>{@code cacio.terminal.tile}</dt><dd>{@code COLSxROWS} of one tile, default 16x8</dd>
 * <dt>{@code cacio.terminal.isig}</dt><dd>whether ^C, ^\ and ^Z stay signals, default true;
 *     false hands them to the application as keys</dd>
 * </dl>
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public final class TerminalSession implements InputDecoder.Listener {

    private static final Logger logger = Logger.getLogger(TerminalSession.class.getName());

    private static TerminalSession instance;

    /** sets the terminal up, once per JVM */
    public static synchronized TerminalSession open(Terminal terminal) throws IOException {
        if (instance != null) {
            throw new IllegalStateException("already open on " + instance.terminal);
        }
        TerminalSession session = new TerminalSession(terminal);
        session.setUp();
        instance = session;
        return session;
    }

    /** @return the open session, or null */
    public static synchronized TerminalSession get() {
        return instance;
    }

    private final Terminal terminal;
    private final OutputStream out;
    private final InputDecoder decoder = new InputDecoder(this);
    private Attributes savedAttributes;
    private Thread reader;
    private volatile boolean closed;

    // what the terminal said about itself
    private volatile int cellWidth;
    private volatile int cellHeight;
    private volatile int textWidth;
    private volatile int textHeight;
    private volatile boolean pixelMouse;
    private volatile boolean kitty;
    private volatile boolean sixel;
    private final CountDownLatch answered = new CountDownLatch(1);

    private Encoder encoder;
    private Dimension screenSize;
    private volatile TerminalGeometry geometry;
    private TileRenderer renderer;
    private TerminalEventSource events;
    private Thread shutdownHook;

    private TerminalSession(Terminal terminal) {
        this.terminal = terminal;
        this.out = terminal.output();
    }

    public Terminal getTerminal() {
        return terminal;
    }

    public Encoder getEncoder() {
        return encoder;
    }

    /** the size the AWT screen has to have */
    public Dimension getScreenSize() {
        return new Dimension(screenSize);
    }

    public TerminalGeometry getGeometry() {
        return geometry;
    }

    public TileRenderer getRenderer() {
        return renderer;
    }

    /** @return whether mouse reports come in pixels */
    public boolean isPixelMouse() {
        return pixelMouse;
    }

    // ---- set up and take down

    private void setUp() throws IOException {
        savedAttributes = terminal.enterRawMode();
        if (Boolean.parseBoolean(System.getProperty("cacio.terminal.isig", "true"))) {
            Attributes raw = terminal.getAttributes();
            raw.setLocalFlags(EnumSet.of(Attributes.LocalFlag.ISIG), true);
            terminal.setAttributes(raw);
        }
        // alternate screen, no cursor, no wrapping, blank
        write("\033[?1049h\033[?25l\033[?7l\033[2J");

        reader = new Thread(this::read, "cacio-terminal-input");
        reader.setDaemon(true);
        reader.start();

        probe();
        encoder = chooseEncoder();
        screenSize = chooseScreenSize();
        geometry = computeGeometry();
        logger.info(() -> "terminal: " + encoder.name() + ", " + geometry
                + (pixelMouse ? ", pixel mouse" : ", cell mouse"));

        // every motion, SGR coordinates, in pixels if the terminal can; bracketed paste
        write("\033[?1003h\033[?1006h" + (pixelMouse ? "\033[?1016h" : "") + "\033[?2004h");
        decoder.setPixelReports(pixelMouse);

        terminal.handle(Terminal.Signal.WINCH, s -> resized());

        shutdownHook = new Thread(this::close, "cacio-terminal-restore");
        Runtime.getRuntime().addShutdownHook(shutdownHook);
    }

    /** puts the terminal back the way it was, safe to call more than once */
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (renderer != null) {
                write(renderer.stop());
            }
            write("\033[?2004l\033[?1016l\033[?1006l\033[?1003l\033]22;default\033\\"
                    + "\033[0m\033[2J\033[?7h\033[?25h\033[?1049l");
            if (savedAttributes != null) {
                terminal.setAttributes(savedAttributes);
            }
            terminal.flush();
        } catch (IOException | RuntimeException e) {
            logger.log(Level.FINE, "restoring the terminal", e);
        }
        if (reader != null) {
            reader.interrupt();
        }
        if (shutdownHook != null && Thread.currentThread() != shutdownHook) {
            try {
                Runtime.getRuntime().removeShutdownHook(shutdownHook);
            } catch (IllegalStateException e) {
                // shutting down already
            }
        }
    }

    // ---- finding out what the terminal can do

    private void probe() {
        String kittyQuery = "\033_Gi=31,s=1,v=1,a=q,t=d,f=24;AAAA\033\\";
        try {
            write("\033[14t\033[16t\033[?1016$p" + kittyQuery + "\033[c");
            long timeout = Long.getLong("cacio.terminal.probeTimeout", 2000);
            if (!answered.await(timeout, TimeUnit.MILLISECONDS)) {
                logger.info("terminal did not answer its device attributes, guessing");
            }
        } catch (IOException e) {
            logger.log(Level.WARNING, "cannot ask the terminal", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String cell = System.getProperty("cacio.terminal.cell");
        if (cell != null) {
            Dimension d = parseSize(cell);
            cellWidth = d.width;
            cellHeight = d.height;
        }
        Size size = terminal.getSize();
        if (cellWidth <= 0 || cellHeight <= 0) {
            if (textWidth > 0 && textHeight > 0 && size.getColumns() > 0 && size.getRows() > 0) {
                cellWidth = textWidth / size.getColumns();
                cellHeight = textHeight / size.getRows();
            } else {
                cellWidth = 8;
                cellHeight = 16;
            }
        }
    }

    private Encoder chooseEncoder() {
        String name = System.getProperty("cacio.terminal.protocol", "auto");
        switch (name) {
        case "kitty":
            return new KittyEncoder();
        case "sixel":
            return new SixelEncoder();
        case "iterm2":
            return new ITerm2Encoder();
        case "blocks":
            return new BlockEncoder();
        default:
            break;
        }
        if (kitty) {
            return new KittyEncoder();
        }
        if (sixel) {
            return new SixelEncoder();
        }
        // the terminal kept quiet: go by what jline makes of its environment
        try {
            Optional<TerminalGraphics> best = TerminalGraphicsManager.getBestProtocol(terminal);
            if (best.isPresent()) {
                return switch (best.get().getProtocol()) {
                    case KITTY -> new KittyEncoder();
                    case SIXEL -> new SixelEncoder();
                    case ITERM2 -> new ITerm2Encoder();
                };
            }
        } catch (RuntimeException | LinkageError e) {
            logger.log(Level.FINE, "jline graphics detection", e);
        }
        return new BlockEncoder();
    }

    private int usableRows(int rows) {
        return Math.max(1, encoder.scrollsAtBottom() ? rows - 1 : rows);
    }

    private Dimension chooseScreenSize() {
        String size = System.getProperty("cacio.terminal.screensize");
        if (size != null) {
            return parseSize(size);
        }
        Size s = terminal.getSize();
        int cols = Math.max(1, s.getColumns());
        int rows = usableRows(Math.max(1, s.getRows()));
        if (!encoder.isPixelProtocol()) {
            // as if the cells were 8x16, too fine for blocks but what Swing lays out for
            return new Dimension(cols * 8, rows * 16);
        }
        double scale = Double.parseDouble(System.getProperty("cacio.terminal.scale", "1"));
        return new Dimension((int) (cols * cellWidth / scale), (int) (rows * cellHeight / scale));
    }

    private TerminalGeometry computeGeometry() {
        Size s = terminal.getSize();
        int cols = Math.max(1, s.getColumns());
        int rows = Math.max(1, s.getRows());
        if (encoder.isPixelProtocol()) {
            return TerminalGeometry.fit(cols, rows, usableRows(rows), cellWidth, cellHeight,
                                        screenSize.width, screenSize.height);
        } else {
            return TerminalGeometry.stretch(cols, rows, usableRows(rows), cellWidth, cellHeight,
                                            screenSize.width, screenSize.height);
        }
    }

    private void resized() {
        try {
            // the cell size may have changed too (a font size change), ask again
            textWidth = textHeight = 0;
            write("\033[14t\033[16t");
        } catch (IOException e) {
            logger.log(Level.FINE, "resize", e);
        }
        geometry = computeGeometry();
    }

    static Dimension parseSize(String s) {
        int x = s.toLowerCase().indexOf('x');
        return new Dimension(Integer.parseInt(s.substring(0, x).trim()), Integer.parseInt(s.substring(x + 1).trim()));
    }

    // ---- output

    /** where the renderer starts: the toolkit has made its screen */
    synchronized void attach(BufferedImage framebuffer, TerminalEventSource events) {
        this.events = events;
        TerminalRobotPeer.events = events;
        String[] tile = System.getProperty("cacio.terminal.tile", "16x8").split("x");
        renderer = new TileRenderer(framebuffer, encoder, () -> geometry, this::write,
                                    Integer.parseInt(tile[0]), Integer.parseInt(tile[1]),
                                    Integer.getInteger("cacio.terminal.fps", 30));
        renderer.start();
    }

    private final Object writeLock = new Object();

    void write(String s) throws IOException {
        write(s.getBytes(StandardCharsets.UTF_8));
    }

    void write(byte[] bytes) throws IOException {
        synchronized (writeLock) {
            out.write(bytes);
            out.flush();
        }
    }

    private volatile String pointer = "default";

    /**
     * The mouse pointer shape, by OSC 22 (kitty, ghostty, foot, xterm...);
     * terminals that do not know it ignore it.
     */
    void setCursor(Cursor cursor) {
        String name = switch (cursor.getType()) {
            case Cursor.CROSSHAIR_CURSOR -> "crosshair";
            case Cursor.TEXT_CURSOR -> "text";
            case Cursor.WAIT_CURSOR -> "wait";
            case Cursor.SW_RESIZE_CURSOR, Cursor.NE_RESIZE_CURSOR -> "nesw-resize";
            case Cursor.SE_RESIZE_CURSOR, Cursor.NW_RESIZE_CURSOR -> "nwse-resize";
            case Cursor.N_RESIZE_CURSOR, Cursor.S_RESIZE_CURSOR -> "ns-resize";
            case Cursor.W_RESIZE_CURSOR, Cursor.E_RESIZE_CURSOR -> "ew-resize";
            case Cursor.HAND_CURSOR -> "pointer";
            case Cursor.MOVE_CURSOR -> "move";
            default -> "default";
        };
        if (name.equals(pointer) || closed) {
            return;
        }
        pointer = name;
        try {
            write("\033]22;" + name + "\033\\");
        } catch (IOException e) {
            logger.log(Level.FINE, "pointer shape", e);
        }
    }

    void beep() {
        try {
            write("\007");
        } catch (IOException e) {
            logger.log(Level.FINE, "beep", e);
        }
    }

    // ---- input

    private void read() {
        InputStream in = terminal.input();
        NonBlockingInputStream nb = in instanceof NonBlockingInputStream n ? n : null;
        byte[] buf = new byte[8192];
        try {
            while (!closed) {
                int n;
                if (nb != null) {
                    // a lone ESC is the escape key once nothing follows it for a moment.
                    // never 0 (forever): jline then reads holding the stream's lock,
                    // and its own shutdown hook, which needs that lock, hangs the JVM
                    n = nb.readBuffered(buf, 0, buf.length, decoder.hasPending() ? 50 : 250);
                    if (n == NonBlockingInputStream.READ_EXPIRED) {
                        decoder.idle();
                        continue;
                    }
                } else {
                    n = in.read(buf);
                }
                if (n < 0) {
                    break;
                }
                decoder.feed(buf, 0, n);
            }
        } catch (IOException e) {
            if (!closed) {
                logger.log(Level.FINE, "terminal input", e);
            }
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "terminal input", e);
        }
    }

    @Override
    public void textAreaPixels(int width, int height) {
        textWidth = width;
        textHeight = height;
        Size size = terminal.getSize();
        if (cellWidth <= 0 && size.getColumns() > 0 && size.getRows() > 0) {
            cellWidth = width / size.getColumns();
            cellHeight = height / size.getRows();
        }
    }

    @Override
    public void cellPixels(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        boolean changed = width != cellWidth || height != cellHeight;
        cellWidth = width;
        cellHeight = height;
        if (changed && encoder != null) {
            geometry = computeGeometry();
        }
    }

    @Override
    public void privateMode(int mode, int value) {
        if (mode == 1016) {
            // 1 set, 2 reset, 3 permanently set: known either way
            pixelMouse = value == 1 || value == 2 || value == 3;
        }
    }

    @Override
    public void kittyGraphics(String reply) {
        if (reply.startsWith("i=31;")) {
            kitty = reply.endsWith(";OK");
        }
    }

    @Override
    public void deviceAttributes(int[] params) {
        sixel = Arrays.stream(params).skip(1).anyMatch(p -> p == 4);
        answered.countDown();
    }

    // ---- input, as AWT events

    private int buttons;
    private int pressX = -1, pressY = -1, pressButton;
    private long lastClickTime;
    private int lastClickX, lastClickY, clickCount;

    private static int mask(int button) {
        return switch (button) {
            case 1 -> MouseEvent.BUTTON1_DOWN_MASK;
            case 2 -> MouseEvent.BUTTON2_DOWN_MASK;
            case 3 -> MouseEvent.BUTTON3_DOWN_MASK;
            default -> 0;
        };
    }

    @Override
    public void mouse(int kind, int button, int x, int y, boolean pixels, int modifiers) {
        TerminalEventSource ev = events;
        TerminalGeometry g = geometry;
        if (ev == null || g == null) {
            return;
        }
        Point p = g.toScreen(x, y, pixels);
        long now = System.currentTimeMillis();
        switch (kind) {
        case InputDecoder.PRESS -> {
            buttons |= mask(button);
            if (now - lastClickTime < 400 && Math.abs(p.x - lastClickX) <= 4 && Math.abs(p.y - lastClickY) <= 4
                && button == pressButton) {
                clickCount++;
            } else {
                clickCount = 1;
            }
            pressX = p.x;
            pressY = p.y;
            pressButton = button;
            ev.postMouseEvent(MouseEvent.MOUSE_PRESSED, p.x, p.y, modifiers | buttons, clickCount, button == 3);
        }
        case InputDecoder.RELEASE -> {
            // the released button is still in the modifiers: cacio tells the button by them
            int before = buttons | mask(button);
            buttons &= ~mask(button);
            ev.postMouseEvent(MouseEvent.MOUSE_RELEASED, p.x, p.y, modifiers | before, clickCount, false);
            // cacio leaves clicks to the backend
            if (button == pressButton && Math.abs(p.x - pressX) <= 2 && Math.abs(p.y - pressY) <= 2) {
                ev.postMouseEvent(MouseEvent.MOUSE_CLICKED, p.x, p.y, modifiers | before, clickCount, false);
                lastClickTime = now;
                lastClickX = p.x;
                lastClickY = p.y;
            }
        }
        case InputDecoder.DRAG -> {
            if (buttons == 0) {
                // the press happened before we were listening
                buttons = mask(button);
            }
            ev.postMouseEvent(MouseEvent.MOUSE_DRAGGED, p.x, p.y, modifiers | buttons, 0, false);
        }
        default -> {
            if (buttons != 0) {
                // a release we never saw (outside the terminal window)
                buttons = 0;
            }
            ev.postMouseEvent(MouseEvent.MOUSE_MOVED, p.x, p.y, modifiers, 0, false);
        }
        }
    }

    @Override
    public void wheel(int rotation, int x, int y, boolean pixels, int modifiers) {
        TerminalEventSource ev = events;
        TerminalGeometry g = geometry;
        if (ev == null || g == null) {
            return;
        }
        Point p = g.toScreen(x, y, pixels);
        ev.postWheelEvent(p.x, p.y, modifiers | buttons, rotation < 0);
    }

    @Override
    public void key(int keyCode, char keyChar, int modifiers) {
        TerminalEventSource ev = events;
        if (ev == null) {
            return;
        }
        // a terminal only says a key was typed: make it go down, type and come up
        ev.postKeyEvent(KeyEvent.KEY_PRESSED, keyCode, keyChar, modifiers);
        if (keyChar != KeyEvent.CHAR_UNDEFINED) {
            ev.postKeyEvent(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, keyChar, modifiers);
        }
        ev.postKeyEvent(KeyEvent.KEY_RELEASED, keyCode, keyChar, modifiers);
    }

    @Override
    public void paste(String text) {
        text.codePoints().forEach(c -> {
            if (c == '\r' || c == '\n') {
                key(KeyEvent.VK_ENTER, '\n', 0);
            } else if (Character.isBmpCodePoint(c)) {
                char ch = (char) c;
                TerminalEventSource ev = events;
                if (ev != null) {
                    ev.postKeyEvent(KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, ch, 0);
                }
            }
        });
    }
}
