package chronus.bridge;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.jar.JarFile;

/**
 * Starts the bridge, once, from whichever entry point the server used: Bukkit plugin, Forge
 * mod or ModLoader mod.
 *
 * <ol>
 *   <li>Gets the JVM's Instrumentation by attaching to itself: Byte Buddy's agent, which on a
 *       JRE talks the attach protocol through JNA. Those jars ride along in
 *       META-INF/chronus/attach/, are unpacked to a private temporary folder
 *       and get a class loader of their own.</li>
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
        File dir = privateDirectory();
        URL[] urls = new URL[ATTACH_JARS.length];
        for (int i = 0; i < ATTACH_JARS.length; i++) {
            File jar = new File(dir, ATTACH_JARS[i]);
            extract("/META-INF/chronus/attach/" + ATTACH_JARS[i], jar);
            jar.deleteOnExit(); // registered after the folder, so deleted before it
            urls[i] = jar.toURI().toURL();
        }
        // Parent: the bootstrap loader only, so a JNA elsewhere on the server cannot get mixed in.
        ClassLoader loader = new URLClassLoader(urls, null);
        Class<?> agent = Class.forName("net.bytebuddy.agent.ByteBuddyAgent", true, loader);
        return (Instrumentation) agent.getMethod("install").invoke(null);
    }

    /**
     * A new folder for the attach jars, with a random name and readable only by the user the
     * server runs as, removed when the server stops. A fixed folder in the shared temp directory
     * would let another user of the machine put a jar of their own there first, and the bridge
     * would load it into the server.
     */
    static File privateDirectory() throws IOException {
        Path dir;
        try {
            dir = Files.createTempDirectory("chronus-bridge-",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } catch (UnsupportedOperationException e) {
            // Windows: no POSIX permissions; there the temp directory belongs to the user already.
            dir = Files.createTempDirectory("chronus-bridge-");
        }
        File folder = dir.toFile();
        folder.deleteOnExit();
        return folder;
    }

    /** Copies a resource of this jar to a new file. */
    private static void extract(String resource, File target) throws IOException {
        InputStream in = BridgeLoader.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("missing " + resource + " in the bridge jar");
        }
        try {
            Files.copy(in, target.toPath());
        } finally {
            in.close();
        }
    }

    /** This jar, wherever the server loaded it from. */
    private static File jarFile() throws Exception {
        java.security.CodeSource source = BridgeLoader.class.getProtectionDomain().getCodeSource();
        String url;
        if (source != null && source.getLocation() != null) {
            url = source.getLocation().toString();
        } else {
            // FML 1.3 defines mod classes without a code source: the class file's own URL then,
            // "jar:file:/.../ChronusBridge.jar!/chronus/bridge/BridgeLoader.class".
            URL self = BridgeLoader.class.getResource("BridgeLoader.class");
            if (self == null || !self.toString().startsWith("jar:")) {
                throw new IOException("cannot find the bridge jar (" + self + ")");
            }
            url = self.toString();
        }
        if (url.startsWith("jar:")) {
            url = url.substring(4, url.indexOf("!/"));
        }
        return new File(new URL(url).toURI());
    }
}
