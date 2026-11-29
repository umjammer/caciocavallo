/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.AWTException;
import java.awt.Desktop;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.HeadlessException;
import java.awt.PrintJob;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.Window;
import java.awt.dnd.DragGestureEvent;
import java.awt.dnd.InvalidDnDOperationException;
import java.awt.dnd.peer.DragSourceContextPeer;
import java.awt.font.TextAttribute;
import java.awt.im.InputMethodHighlight;
import java.awt.im.spi.InputMethodDescriptor;
import java.awt.image.ColorModel;
import java.awt.peer.DesktopPeer;
import java.awt.peer.FontPeer;
import java.awt.peer.FramePeer;
import java.awt.peer.RobotPeer;
import java.awt.peer.SystemTrayPeer;
import java.awt.peer.TrayIconPeer;
import java.util.Map;
import java.util.Properties;

import com.github.caciocavallosilano.cacio.peer.CacioToolkit;
import com.github.caciocavallosilano.cacio.peer.PlatformWindowFactory;
import com.github.caciocavallosilano.cacio.peer.managed.FullScreenWindowFactory;
import sun.awt.LightweightFrame;
import sun.awt.datatransfer.DataTransferer;


/**
 * AWT on a text terminal.
 * <p>
 * Uses cacio's managed windows: every toplevel lives in one
 * {@link TerminalScreen}, decorated by cacio, and the screen goes out to the
 * terminal through {@link TerminalSession}, which has to be open before this
 * toolkit is made. {@link TerminalToolkitInstaller} does both.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public class TerminalToolkit extends CacioToolkit {

    /*
     * CacioToolkit's constructor already asks for the window factory, so this
     * must not have an initializer, it would wipe out what was made then.
     */
    private PlatformWindowFactory platformWindowFactory;
    private TerminalScreen screen;

    public TerminalToolkit() {
        setDecorateWindows(true);
    }

    @Override
    public synchronized PlatformWindowFactory getPlatformWindowFactory() {
        if (platformWindowFactory == null) {
            TerminalSession session = TerminalSession.get();
            if (session == null) {
                throw new IllegalStateException("no terminal, open a TerminalSession first");
            }
            screen = new TerminalScreen(session);
            TerminalEventSource events = new TerminalEventSource(screen);
            platformWindowFactory = new FullScreenWindowFactory(screen, events);
            session.attach(screen.getFramebuffer(), events);
        }
        return platformWindowFactory;
    }

    TerminalScreen getScreen() {
        getPlatformWindowFactory();
        return screen;
    }

    @Override
    public InputMethodDescriptor getInputMethodAdapterDescriptor() throws AWTException {
        return null;
    }

    @Override
    public DragSourceContextPeer createDragSourceContextPeer(DragGestureEvent dge) throws InvalidDnDOperationException {
        throw new InvalidDnDOperationException("no drag and drop on a terminal");
    }

    @Override
    public TrayIconPeer createTrayIcon(TrayIcon target) throws HeadlessException, AWTException {
        throw new AWTException("no tray on a terminal");
    }

    @Override
    public SystemTrayPeer createSystemTray(SystemTray target) {
        return null;
    }

    @Override
    public boolean isTraySupported() {
        return false;
    }

    @Override
    public FontPeer getFontPeer(String name, int style) {
        return null;
    }

    @Override
    public RobotPeer createRobot(GraphicsDevice screen) throws AWTException {
        return new TerminalRobotPeer(getScreen());
    }

    protected int getScreenWidth() {
        return FullScreenWindowFactory.getScreenDimension().width;
    }

    protected int getScreenHeight() {
        return FullScreenWindowFactory.getScreenDimension().height;
    }

    @Override
    protected boolean syncNativeQueue(long timeout) {
        return false;
    }

    @Override
    public void grab(Window w) {
    }

    @Override
    public void ungrab(Window w) {
    }

    @Override
    public boolean isDesktopSupported() {
        return false;
    }

    @Override
    public boolean isTaskbarSupported() {
        return false;
    }

    @Override
    public DesktopPeer createDesktopPeer(Desktop target) throws HeadlessException {
        throw new UnsupportedOperationException("no desktop on a terminal");
    }

    @Override
    public ColorModel getColorModel() throws HeadlessException {
        return getScreen().getColorModel();
    }

    @Override
    public void sync() {
    }

    @Override
    public PrintJob getPrintJob(Frame frame, String jobtitle, Properties props) {
        return null;
    }

    @Override
    public void beep() {
        TerminalSession session = TerminalSession.get();
        if (session != null) {
            session.beep();
        }
    }

    @Override
    public Map<TextAttribute, ?> mapInputMethodHighlight(InputMethodHighlight highlight) throws HeadlessException {
        return null;
    }

    @Override
    public FramePeer createLightweightFrame(LightweightFrame target) throws HeadlessException {
        return null;
    }

    @Override
    public DataTransferer getDataTransferer() {
        return null;
    }
}
