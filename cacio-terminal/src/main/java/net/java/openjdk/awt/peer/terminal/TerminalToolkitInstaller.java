/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.matcher.ElementMatchers;
import net.bytebuddy.pool.TypePool;
import org.jline.terminal.Terminal;


/**
 * Makes {@link TerminalToolkit} the AWT toolkit.
 * <p>
 * Since JDK 9 the {@code awt.toolkit} and {@code java.awt.graphicsenv} system
 * properties are ignored, so, as in cacio-tta, cacio-sdl2 and cacio-escher,
 * the toolkit is set by reflection into {@code Toolkit.toolkit} and
 * {@code GraphicsEnvironment.getLocalGraphicsEnvironment()} is redefined with
 * ByteBuddy. Only {@link TerminalInterceptor} goes into the bootstrap
 * classloader, by {@link Instrumentation#appendToBootstrapClassLoaderSearch}
 * (Unsafe injection is gone as of JDK 26).
 * <p>
 * Has to run before anything touches AWT, and needs
 * {@code -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true}
 * and the {@code --add-exports}/{@code --add-opens} in {@code bin/cacio-terminal}.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public final class TerminalToolkitInstaller {

    private static boolean installed;

    private TerminalToolkitInstaller() {
    }

    /**
     * Opens a session on {@code terminal} and installs the toolkit on it.
     */
    public static synchronized TerminalSession install(Terminal terminal) throws IOException {
        if (installed) {
            return TerminalSession.get();
        }
        TerminalSession session = TerminalSession.get() != null ? TerminalSession.get() : TerminalSession.open(terminal);

        // cacio reads the screen size once, when FullScreenWindowFactory loads
        Dimension size = session.getScreenSize();
        System.setProperty("cacio.managed.screensize", size.width + "x" + size.height);
        System.setProperty("awt.toolkit", TerminalToolkit.class.getName());
        System.setProperty("java.awt.graphicsenv", TerminalGraphicsEnvironment.class.getName());
        System.setProperty("java.awt.headless", "false");
        if (System.getProperty("swing.defaultlaf") == null) {
            System.setProperty("swing.defaultlaf", "javax.swing.plaf.metal.MetalLookAndFeel");
        }

        try {
            Field defaultHeadless = GraphicsEnvironment.class.getDeclaredField("defaultHeadless");
            defaultHeadless.setAccessible(true);
            defaultHeadless.set(null, Boolean.FALSE);
            Field headless = GraphicsEnvironment.class.getDeclaredField("headless");
            headless.setAccessible(true);
            headless.set(null, Boolean.FALSE);

            injectGraphicsEnvironment();
            PostEventShim.installIfNeeded();

            Field toolkit = Toolkit.class.getDeclaredField("toolkit");
            toolkit.setAccessible(true);
            toolkit.set(null, new TerminalToolkit());
        } catch (ReflectiveOperationException e) {
            session.close();
            throw new IllegalStateException("cannot install the terminal toolkit", e);
        } catch (RuntimeException | IOException e) {
            session.close();
            throw e;
        }
        installed = true;
        return session;
    }

    private static void injectGraphicsEnvironment() throws IOException, ReflectiveOperationException {
        injectIntoBootstrapClassLoader(ByteBuddyAgent.install(), TerminalInterceptor.class);

        // the injected copy is a different class from the one on the app
        // classpath, so the environment has to be handed to that copy
        Class<?> injected = Class.forName(TerminalInterceptor.class.getName(), true, null);
        injected.getMethod("setLocalGraphicsEnvironment", GraphicsEnvironment.class)
                .invoke(null, new TerminalGraphicsEnvironment());

        new ByteBuddy()
                .redefine(TypePool.Default.ofSystemLoader().describe("java.awt.GraphicsEnvironment").resolve(),
                          ClassFileLocator.ForClassLoader.ofSystemLoader())
                .method(ElementMatchers.named("getLocalGraphicsEnvironment"))
                .intercept(MethodDelegation.to(injected))
                .make()
                .load(Object.class.getClassLoader(), ClassReloadingStrategy.fromInstalledAgent());
    }

    private static void injectIntoBootstrapClassLoader(Instrumentation instrumentation, Class<?>... classes) throws IOException {
        Path jar = Files.createTempFile("cacio-terminal-bootstrap", ".jar");
        jar.toFile().deleteOnExit();
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            for (Class<?> clazz : classes) {
                String name = clazz.getName().replace('.', '/').concat(".class");
                out.putNextEntry(new JarEntry(name));
                try (InputStream in = clazz.getClassLoader().getResourceAsStream(name)) {
                    in.transferTo(out);
                }
                out.closeEntry();
            }
        }
        instrumentation.appendToBootstrapClassLoaderSearch(new JarFile(jar.toFile()));
    }
}
