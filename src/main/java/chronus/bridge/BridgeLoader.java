package chronus.bridge;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.jar.JarFile;

/**
 * Starts the bridge, once, from whichever entry point the server used: Bukkit plugin, Forge
 * mod or ModLoader mod.
 *
 * <ol>
 *   <li>Gets the JVM's Instrumentation by attaching to itself: Byte Buddy's agent, which on a
 *       JRE talks the attach protocol through JNA. Those jars ride along in
 *       META-INF/chronus/attach/ and get a class loader of their own.</li>
 *   <li>Puts this jar on the system class path, so the server's classes can call the bridge.</li>
 *   <li>Hands over to {@code chronus.bridge.core.Installer}, loaded from there.</li>
 * </ol>
 */
public final class BridgeLoader {

    private static final String[] ATTACH_JARS = {"byte-buddy-agent.jar", "jna.jar", "jna-platform.jar"};

    private BridgeLoader() {
    }

    public static synchronized void load(String host) {
        if (System.getProperty("chronus.bridge") != null) {
            return; // already started (another entry point, or -javaagent)
        }
        System.setProperty("chronus.bridge", host);
        try {
            Instrumentation instrumentation = attach();
            instrumentation.appendToSystemClassLoaderSearch(new JarFile(jarFile()));
            Class<?> installer = Class.forName("chronus.bridge.core.Installer", true, ClassLoader.getSystemClassLoader());
            installer.getMethod("install", Instrumentation.class, String.class).invoke(null, instrumentation, host);
        } catch (Throwable t) {
            System.out.println("[ChronusBridge] ERROR: could not start: " + t);
            System.out.println("[ChronusBridge] If this JVM does not allow attaching, start the server with"
                    + " -javaagent:<path to ChronusBridge.jar> in front of -jar instead.");
            t.printStackTrace();
        }
    }

    /** Byte Buddy's ByteBuddyAgent.install(), from the bundled jars. */
    private static Instrumentation attach() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"), "chronus-bridge-attach");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        URL[] urls = new URL[ATTACH_JARS.length];
        for (int i = 0; i < ATTACH_JARS.length; i++) {
            File jar = new File(dir, ATTACH_JARS[i]);
            extract("/META-INF/chronus/attach/" + ATTACH_JARS[i], jar);
            urls[i] = jar.toURI().toURL();
        }
        // Parent: the bootstrap loader only, so a JNA elsewhere on the server cannot get mixed in.
        ClassLoader loader = new URLClassLoader(urls, null);
        Class<?> agent = Class.forName("net.bytebuddy.agent.ByteBuddyAgent", true, loader);
        return (Instrumentation) agent.getMethod("install").invoke(null);
    }

    /** Copies a resource of this jar to a file (always: an older bridge may have left its own). */
    private static void extract(String resource, File target) throws IOException {
        InputStream in = BridgeLoader.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("missing " + resource + " in the bridge jar");
        }
        File part = new File(target.getPath() + "." + System.nanoTime() + ".part");
        try {
            OutputStream out = new FileOutputStream(part);
            try {
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
        if (!part.renameTo(target)) {
            target.delete();
            if (!part.renameTo(target)) {
                part.delete();
                if (!target.isFile()) {
                    throw new IOException("cannot write " + target);
                }
            }
        }
    }

    /** This jar, wherever the server loaded it from. */
    private static File jarFile() throws Exception {
        URL location = BridgeLoader.class.getProtectionDomain().getCodeSource().getLocation();
        String url = location.toString();
        if (url.startsWith("jar:")) {
            url = url.substring(4, url.indexOf("!/"));
        }
        return new File(new URL(url).toURI());
    }
}
