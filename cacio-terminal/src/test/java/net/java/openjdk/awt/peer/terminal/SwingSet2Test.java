/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;


/**
 * Runs the JDK's SwingSet2 demo on cacio-terminal, against a
 * {@link VirtualTerminal} that decodes the kitty graphics it is sent, and
 * drives it the way a terminal would: SGR mouse reports in pixels and escape
 * sequences for keys. Screenshots of what the terminal showed end up in
 * {@code target/}.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
class SwingSet2Test {

    /** the JDK demo, overridable with -Dswingset2.jar=... */
    static final Path SWINGSET2 = Path.of(System.getProperty("swingset2.jar",
            System.getProperty("java.home") + "/demo/jfc/SwingSet2/SwingSet2.jar"));

    static final Path TARGET = Path.of(System.getProperty("user.dir"), "target");

    @Test
    void swingSet2() throws Exception {
        assumeTrue(Files.exists(SWINGSET2), SWINGSET2 + " not found");

        // 160x50 cells of 8x16: a 1280x800 screen
        VirtualTerminal vt = new VirtualTerminal(160, 50, 8, 16);
        TerminalSession session = TerminalToolkitInstaller.install(vt.jline());
        assertEquals("kitty", session.getEncoder().name());
        assertTrue(session.isPixelMouse());
        assertTrue(vt.isPixelMouse());
        assertEquals(1280, session.getScreenSize().width);
        assertEquals(800, session.getScreenSize().height);
        assertTrue(session.getGeometry().isOneToOne());

        Thread demo = new Thread(SwingSet2Test::launchSwingSet2, "SwingSet2");
        demo.setDaemon(true);
        demo.start();

        waitFor(() -> showingFrame() != null, 60_000);
        Frame frame = showingFrame();
        assertNotNull(frame, "SwingSet2 did not open a window");
        System.err.println("SwingSet2 frame: " + frame.getBounds());

        // the demo loads its demos one by one, wait until the screen holds still
        waitFor(() -> vt.quietFor() > 3000, 90_000);
        BufferedImage shown = vt.snapshot();
        ImageIO.write(shown, "png", TARGET.resolve("swingset2-terminal.png").toFile());
        int colors = colors(shown, frame.getBounds());
        System.err.println("images: " + vt.images() + ", colors in the frame: " + colors);
        assertTrue(colors > 50, "the frame looks empty: " + colors + " colours");

        // what the terminal shows is what AWT painted
        BufferedImage fb = ((TerminalToolkit) java.awt.Toolkit.getDefaultToolkit()).getScreen().getFramebuffer();
        assertEquals(fb.getRGB(frame.getX() + 40, frame.getY() + 40), shown.getRGB(frame.getX() + 40, frame.getY() + 40));

        // mouse: open the first menu by clicking it
        JMenu menu = firstMenu(frame);
        assertNotNull(menu, "no menu bar");
        Rectangle m = onScreen(menu);
        System.err.println("menu " + menu.getText() + " at " + m);
        vt.click(m.x + m.width / 2, m.y + m.height / 2);
        waitFor(menu::isPopupMenuVisible, 10_000);
        assertTrue(menu.isPopupMenuVisible(), "menu did not open on a click");

        Rectangle popup = onScreen(menu.getPopupMenu());
        waitFor(() -> vt.quietFor() > 1000, 10_000);
        BufferedImage open = vt.snapshot();
        ImageIO.write(open, "png", TARGET.resolve("swingset2-terminal-menu.png").toFile());
        assertTrue(differs(shown, open, popup), "the open menu did not reach the terminal");

        // keyboard: escape closes it again
        vt.send("\033");
        waitFor(() -> !menu.isPopupMenuVisible(), 10_000);
        assertTrue(!menu.isPopupMenuVisible(), "escape did not close the menu");

        // mouse wheel and motion do not upset anything
        vt.move(frame.getX() + frame.getWidth() / 2, frame.getY() + frame.getHeight() / 2);
        vt.send("\033[<65;" + (frame.getX() + 300) + ";" + (frame.getY() + 300) + "M");

        // drag the frame by its title bar
        Point before = frame.getLocation();
        int tx = frame.getX() + frame.getWidth() / 2, ty = frame.getY() + 8;
        vt.move(tx, ty);
        vt.press(tx, ty);
        for (int i = 1; i <= 10; i++) {
            vt.drag(tx + i * 3, ty + i * 2);
        }
        vt.release(tx + 30, ty + 20);
        waitFor(() -> !frame.getLocation().equals(before), 10_000);
        System.err.println("dragged from " + before + " to " + frame.getLocation());
        assertEquals(new Point(before.x + 30, before.y + 20), frame.getLocation(), "the title bar drag did not move the frame");

        waitFor(() -> vt.quietFor() > 1500, 10_000);
        ImageIO.write(vt.snapshot(), "png", TARGET.resolve("swingset2-terminal-moved.png").toFile());

        session.close();
    }

    static void launchSwingSet2() {
        try {
            ClassLoader loader = new URLClassLoader("swingset2", new URL[] { SWINGSET2.toUri().toURL() },
                                                    SwingSet2Test.class.getClassLoader());
            Method main = Class.forName("SwingSet2", true, loader).getMethod("main", String[].class);
            main.invoke(null, (Object) new String[0]);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static void waitFor(BooleanSupplier done, long timeoutMillis) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMillis;
        while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(50);
        }
    }

    /** a frame that is up and laid out: it says it is showing before it has a size */
    static Frame showingFrame() {
        for (Frame frame : Frame.getFrames()) {
            if (frame.isShowing() && frame.getWidth() > 0 && frame.getHeight() > 0) {
                return frame;
            }
        }
        return null;
    }

    static JMenu firstMenu(Container c) {
        for (Component child : c.getComponents()) {
            if (child instanceof JMenuBar bar && bar.getMenuCount() > 0) {
                return bar.getMenu(0);
            }
            if (child instanceof Container cc) {
                JMenu m = firstMenu(cc);
                if (m != null) {
                    return m;
                }
            }
        }
        return null;
    }

    static Rectangle onScreen(Component c) throws Exception {
        Rectangle[] r = new Rectangle[1];
        SwingUtilities.invokeAndWait(() -> r[0] = new Rectangle(c.getLocationOnScreen(), c.getSize()));
        return r[0];
    }

    static int colors(BufferedImage image, Rectangle r) {
        Rectangle in = r.intersection(new Rectangle(image.getWidth(), image.getHeight()));
        Set<Integer> set = new HashSet<>();
        for (int y = in.y; y < in.y + in.height; y += 2) {
            for (int x = in.x; x < in.x + in.width; x += 2) {
                set.add(image.getRGB(x, y));
            }
        }
        return set.size();
    }

    static boolean differs(BufferedImage a, BufferedImage b, Rectangle r) {
        Rectangle in = r.intersection(new Rectangle(a.getWidth(), a.getHeight()));
        int n = 0;
        for (int y = in.y; y < in.y + in.height; y++) {
            for (int x = in.x; x < in.x + in.width; x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    n++;
                }
            }
        }
        return n > in.width * in.height / 10;
    }
}
