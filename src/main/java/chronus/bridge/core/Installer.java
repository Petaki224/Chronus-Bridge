package chronus.bridge.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.util.ArrayList;
import java.util.List;

/**
 * Puts the {@link PacketTransformer} in place: for classes still to be loaded, and by
 * retransforming the ones the server has already loaded. Lives on the system class path, like
 * the server's own classes, so the patched code can call {@link Bridge}.
 *
 * <p>Also the Java agent entry point ({@code -javaagent:ChronusBridge.jar}), for JVMs that do
 * not allow attaching at runtime.
 */
public final class Installer {

    private static boolean installed;

    private Installer() {
    }

    public static void premain(String args, Instrumentation instrumentation) {
        System.setProperty("chronus.bridge", "Java agent");
        install(instrumentation, "Java agent");
    }

    public static void agentmain(String args, Instrumentation instrumentation) {
        premain(args, instrumentation);
    }

    public static synchronized void install(Instrumentation instrumentation, String host) {
        if (installed) {
            return;
        }
        installed = true;
        Bridge.log("starting as " + host + " (link version " + Link.VERSION + ")");
        PacketTransformer transformer = new PacketTransformer();
        instrumentation.addTransformer(transformer, true);
        List<Class<?>> loaded = new ArrayList<Class<?>>();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            if (type.isArray() || type.isPrimitive() || type.getClassLoader() == null
                    || PacketTransformer.skip(type.getName().replace('.', '/'))
                    || !instrumentation.isModifiableClass(type)) {
                continue;
            }
            byte[] bytes = classBytes(type);
            if (bytes != null && PacketTransformer.isTarget(bytes)) {
                loaded.add(type);
            }
        }
        // Only the targets: retransforming makes the JVM verify a class again, and the verifier
        // loads classes it names. For some mods that is too early (Galacticraft's player class on
        // Tekkit 1.6.4), and FML then refuses that class for good.
        retransform(instrumentation, loaded);
    }

    private static void retransform(Instrumentation instrumentation, List<Class<?>> types) {
        if (types.isEmpty()) {
            return;
        }
        try {
            instrumentation.retransformClasses(types.toArray(new Class<?>[0]));
        } catch (Throwable all) {
            for (Class<?> type : types) { // one bad class must not keep the others unpatched
                try {
                    instrumentation.retransformClasses(type);
                } catch (Throwable t) {
                    Bridge.log("ERROR: could not retransform " + type.getName() + ": " + t);
                }
            }
        }
    }

    /**
     * The name a class has in its jar, when its class loader renames classes as it loads them:
     * FML 1.5/1.6 turn ei into net.minecraft.network.packet.Packet, and know the way back
     * ({@code untransformName}). Null when the loader does not rename.
     */
    private static String originalName(ClassLoader loader, String name) {
        for (Class<?> c = loader.getClass(); c != null && c != ClassLoader.class; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Method untransform = c.getDeclaredMethod("untransformName", String.class);
                untransform.setAccessible(true);
                Object original = untransform.invoke(loader, name);
                return original instanceof String && !original.equals(name) ? (String) original : null;
            } catch (NoSuchMethodException next) {
                // look in the superclass
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    /** The class file as the class loader has it (for finding the classes to retransform). */
    private static byte[] classBytes(Class<?> type) {
        InputStream in = null;
        try {
            ClassLoader loader = type.getClassLoader();
            in = loader.getResourceAsStream(type.getName().replace('.', '/') + ".class");
            if (in == null) {
                String original = originalName(loader, type.getName());
                if (original == null) {
                    return null;
                }
                in = loader.getResourceAsStream(original.replace('.', '/') + ".class");
                if (in == null) {
                    return null;
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing to do
                }
            }
        }
    }
}
