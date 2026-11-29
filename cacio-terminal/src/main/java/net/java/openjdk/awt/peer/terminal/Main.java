/*
 * Copyright (c) 2026 by Naohide Sano, All rights reserved.
 *
 * Programmed by Naohide Sano
 */

package net.java.openjdk.awt.peer.terminal;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarFile;

import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;


/**
 * Runs an unmodified AWT/Swing application in the terminal.
 * <pre>
 * java &lt;flags, see bin/cacio-terminal&gt; net.java.openjdk.awt.peer.terminal.Main -jar SwingSet2.jar
 * java &lt;flags&gt; net.java.openjdk.awt.peer.terminal.Main [-cp path] com.example.App args...
 * </pre>
 * The terminal is the screen, so the application's own {@code System.out}
 * and {@code System.err} would scribble over it: they go to the file named by
 * {@code cacio.terminal.log}, by default {@code cacio-terminal.log} in the
 * temporary directory. ^C quits.
 *
 * @author <a href="mailto:umjammer@gmail.com">Naohide Sano</a> (nsano)
 * @version 0.00 2026-11-29 nsano initial version <br>
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        List<URL> path = new ArrayList<>();
        String mainClass = null;
        int i = 0;
        while (i < args.length && mainClass == null) {
            switch (args[i]) {
            case "-jar" -> {
                Path jar = Path.of(args[++i]);
                path.add(jar.toUri().toURL());
                try (JarFile jf = new JarFile(jar.toFile())) {
                    mainClass = jf.getManifest().getMainAttributes().getValue("Main-Class");
                }
                if (mainClass == null) {
                    usage(jar + " has no Main-Class");
                }
            }
            case "-cp", "-classpath" -> {
                for (String p : args[++i].split(java.io.File.pathSeparator)) {
                    path.add(Path.of(p).toUri().toURL());
                }
            }
            default -> {
                if (args[i].startsWith("-")) {
                    usage("unknown option " + args[i]);
                }
                mainClass = args[i];
            }
            }
            i++;
        }
        if (mainClass == null) {
            usage(null);
        }
        String[] appArgs = Arrays.copyOfRange(args, i, args.length);

        Terminal terminal = TerminalBuilder.builder()
                .system(true)
                .nativeSignals(true)
                .signalHandler(Terminal.SignalHandler.SIG_DFL)
                .build();
        if (Terminal.TYPE_DUMB.equals(terminal.getType()) || Terminal.TYPE_DUMB_COLOR.equals(terminal.getType())) {
            System.err.println("cacio-terminal: not on a terminal (" + terminal.getType() + ")");
            System.exit(1);
        }

        // from here on the terminal is the screen
        Path log = Path.of(System.getProperty("cacio.terminal.log",
                System.getProperty("java.io.tmpdir") + "/cacio-terminal.log"));
        PrintStream logStream = new PrintStream(new FileOutputStream(log.toFile(), true), true);
        PrintStream console = System.err;
        System.setOut(logStream);
        System.setErr(logStream);

        TerminalSession session;
        try {
            session = TerminalToolkitInstaller.install(terminal);
        } catch (IOException | RuntimeException e) {
            console.println("cacio-terminal: " + e);
            throw e;
        }

        ClassLoader loader = path.isEmpty() ? Main.class.getClassLoader()
                : new URLClassLoader("app", path.toArray(URL[]::new), Main.class.getClassLoader());
        Thread.currentThread().setContextClassLoader(loader);
        Method main = Class.forName(mainClass, true, loader).getMethod("main", String[].class);
        try {
            main.invoke(null, (Object) appArgs);
        } catch (InvocationTargetException e) {
            session.close();
            console.println("cacio-terminal: " + mainClass + " failed, see " + log);
            e.getCause().printStackTrace();
            System.exit(1);
        }
    }

    private static void usage(String message) {
        if (message != null) {
            System.err.println("cacio-terminal: " + message);
        }
        System.err.println("usage: cacio-terminal [-cp path] main.Class [args...]");
        System.err.println("       cacio-terminal -jar app.jar [args...]");
        System.exit(2);
    }

    static {
        // keep java.util.logging off the screen too, it holds on to the original System.err
        try {
            if (System.getProperty("java.util.logging.config.file") == null) {
                Path conf = Files.createTempFile("cacio-terminal-logging", ".properties");
                conf.toFile().deleteOnExit();
                String log = System.getProperty("cacio.terminal.log",
                        System.getProperty("java.io.tmpdir") + "/cacio-terminal.log").replace("\\", "/");
                Files.writeString(conf, """
                        handlers=java.util.logging.FileHandler
                        .level=INFO
                        java.util.logging.FileHandler.pattern=%s
                        java.util.logging.FileHandler.append=true
                        java.util.logging.FileHandler.formatter=java.util.logging.SimpleFormatter
                        """.formatted(log + ".jul"));
                System.setProperty("java.util.logging.config.file", conf.toString());
            }
        } catch (IOException e) {
            // stays on stderr then
        }
    }
}
