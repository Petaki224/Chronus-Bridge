package chronus.bridge.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/**
 * Loads the stand-in server classes of package {@code testserver} through the
 * {@link PacketTransformer}, the way the bridge patches a real server, and calls them.
 */
final class TestServer extends ClassLoader {

    /** Classes the transformer changed. */
    final Set<String> patched = new HashSet<String>();

    private final Class<?> packetClass;
    private final Constructor<?> newManager;
    private final Constructor<?> newPacket;
    private final Method readPacket;
    private final Method sendPacket;
    private final Method write;

    TestServer() throws Exception {
        super(TestServer.class.getClassLoader());
        packetClass = loadClass("testserver.Packet");
        Class<?> managerClass = loadClass("testserver.NetworkManager");
        newManager = managerClass.getConstructor(InputStream.class, java.io.OutputStream.class);
        newPacket = packetClass.getConstructor(int.class, byte[].class);
        readPacket = managerClass.getMethod("readPacket");
        sendPacket = managerClass.getMethod("sendPacket", packetClass);
        write = packetClass.getMethod("write", packetClass, DataOutputStream.class);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!name.startsWith("testserver.")) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                String internal = name.replace('.', '/');
                byte[] bytes = classBytes(internal + ".class");
                byte[] changed = new PacketTransformer().transform(this, internal, null, null, bytes);
                if (changed != null) {
                    patched.add(name);
                    bytes = changed;
                }
                loaded = defineClass(name, bytes, 0, bytes.length);
            }
            return loaded;
        }
    }

    private static byte[] classBytes(String resource) throws ClassNotFoundException {
        InputStream in = TestServer.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new ClassNotFoundException(resource);
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            in.close();
            return out.toByteArray();
        } catch (IOException e) {
            throw new ClassNotFoundException(resource, e);
        }
    }

    /** A network manager that reads {@code client} and writes to {@code out}. */
    Object manager(byte[] client, ByteArrayOutputStream out) throws Exception {
        return newManager.newInstance(new ByteArrayInputStream(client), out);
    }

    Object packet(int id, byte[] payload) throws Exception {
        return newPacket.newInstance(id, payload);
    }

    /** The manager reads one packet, as the server's reader thread does. */
    Object read(Object manager) throws Exception {
        return call(readPacket, manager);
    }

    /** The manager sends one packet, as the server's writer thread does. */
    void send(Object manager, Object packet) throws Exception {
        call(sendPacket, manager, packet);
    }

    /** Calls the packet writer directly, without the network manager (so without Bridge.enter). */
    void writeDirectly(Object packet, ByteArrayOutputStream out) throws Exception {
        call(write, null, packet, new DataOutputStream(out));
    }

    int id(Object packet) throws Exception {
        return packetClass.getField("id").getInt(packet);
    }

    byte[] payload(Object packet) throws Exception {
        return (byte[]) packetClass.getField("payload").get(packet);
    }

    private static Object call(Method method, Object target, Object... args) throws Exception {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            throw cause instanceof Exception ? (Exception) cause : new RuntimeException(cause);
        }
    }
}
