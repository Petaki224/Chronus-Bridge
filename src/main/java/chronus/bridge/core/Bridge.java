package chronus.bridge.core;

import org.objectweb.asm.Type;

import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The runtime side of the bridge: the server's packet reader and writer hand their calls here
 * (see {@link PacketTransformer}). For a connection from Chronus it frames what the server
 * writes and reports what it reads (see {@link Link}); any other connection runs the server's
 * own code untouched.
 */
public final class Bridge {

    /** The network manager whose reader or writer is being called on this thread. */
    private static final ThreadLocal<Object> CURRENT = new ThreadLocal<Object>();

    /** Set while the bridge itself calls the reader or writer: their own code must run then. */
    private static final ThreadLocal<Boolean> INSIDE = new ThreadLocal<Boolean>();

    /** One entry per network manager; weak, so closed connections disappear with them. */
    private static final Map<Object, Connection> CONNECTIONS = Collections.synchronizedMap(new WeakHashMap<Object, Connection>());

    private Bridge() {
    }

    static void log(String message) {
        System.out.println("[ChronusBridge] " + message);
    }

    /** Called by the network manager right before it reads or writes a packet. */
    public static void enter(Object manager) {
        CURRENT.set(manager);
    }

    /**
     * Whether the reader/writer should hand this call to the bridge: for a Chronus connection,
     * and for a connection whose first packet has not been read yet (it may be one).
     */
    public static boolean active() {
        if (INSIDE.get() != null) {
            return false;
        }
        Object manager = CURRENT.get();
        if (manager == null) {
            return false;
        }
        Connection connection = CONNECTIONS.get(manager);
        return connection == null || connection.framed;
    }

    /** The packet reader, for a connection handed to the bridge: {@code args} are its arguments. */
    public static Object read(Class<?> packetClass, Object[] args) throws IOException {
        Original original = Original.of(packetClass);
        Object manager = CURRENT.get();
        if (original.inputArg < 0 || !(args[original.inputArg] instanceof InputStream)) {
            return original.read(args);
        }
        return connection(manager).read(original, args);
    }

    /** The packet writer, for a connection handed to the bridge: {@code args} are the packet and the stream. */
    public static void write(Class<?> packetClass, Object[] args) throws IOException {
        Original original = Original.of(packetClass);
        Connection connection = CONNECTIONS.get(CURRENT.get());
        if (connection == null || !connection.framed) {
            original.write(args);
            return;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        original.write(new Object[] {args[0], new DataOutputStream(bytes)});
        byte[] packet = bytes.toByteArray();
        connection.frame((DataOutput) args[1], Link.PACKET, packet, false);
        if (packet.length > 0 && packet[0] == 0x01 && !connection.loggedIn) {
            // The server's login: the player is in game from here on. Report where the reader
            // stands, so Chronus has a boundary even if the client sends nothing after this.
            connection.loggedIn = true;
            connection.frame((DataOutput) args[1], Link.CONSUMED, Connection.longBytes(connection.boundary), true);
        }
    }

    private static Connection connection(Object manager) {
        synchronized (CONNECTIONS) {
            Connection connection = CONNECTIONS.get(manager);
            if (connection == null) {
                connection = new Connection(manager);
                CONNECTIONS.put(manager, connection);
            }
            return connection;
        }
    }

    /** State of one connection (one network manager). */
    private static final class Connection {
        private final Object manager;
        private final Field outputField;
        private CountingInput counter;
        private DataInputStream data;
        private Object source;
        private boolean decided;
        volatile boolean framed;
        volatile boolean loggedIn;
        /** Client bytes read up to the end of the last whole packet. */
        volatile long boundary;

        Connection(Object manager) {
            this.manager = manager;
            this.outputField = findOutput(manager.getClass());
        }

        /** Reads one packet for the server; on a Chronus link, takes out commands and reports the boundary. */
        Object read(Original original, Object[] args) throws IOException {
            Object in = args[original.inputArg];
            if (in != source) {
                // First read, or the server put a new stream in place (1.3+ starts encryption):
                // keep counting where the old one stopped.
                long count = counter == null ? 0 : counter.count();
                counter = new CountingInput((InputStream) in, count);
                data = new DataInputStream(counter);
                source = in;
            }
            if (!decided) {
                framed = counter.readGreeting(Link.GREETING);
                decided = true;
                if (framed) {
                    counter.resetCount();
                    frame(output(), Link.HELLO, new byte[] {Link.VERSION}, true);
                }
            }
            args[original.inputArg] = data;
            if (!framed) {
                return original.read(args);
            }
            while (true) {
                counter.startCapture();
                Object packet = original.read(args);
                byte[] bytes = counter.endCapture();
                if (packet == null) {
                    return null;
                }
                boundary = counter.count();
                if (!loggedIn) {
                    return packet;
                }
                String command = command(bytes);
                if (command != null) {
                    frame(output(), Link.COMMAND, command.getBytes(StandardCharsets.UTF_8), false);
                } else if (isForgeHandshake(bytes)) {
                    frame(output(), Link.FORWARD, bytes, false);
                } else {
                    report();
                    return packet;
                }
                report(); // the taken-out packet was read too: its end is a boundary as well
            }
        }

        private void report() throws IOException {
            frame(output(), Link.CONSUMED, longBytes(counter.count()), true);
        }

        static byte[] longBytes(long value) {
            byte[] bytes = new byte[8];
            for (int i = 7; i >= 0; i--) {
                bytes[i] = (byte) value;
                value >>>= 8;
            }
            return bytes;
        }

        /**
         * Writes one frame in a single write call: DataOutputStream.write is synchronized, so a
         * frame from the reader thread never lands inside one from the writer thread.
         */
        void frame(DataOutput out, int type, byte[] data, boolean flush) throws IOException {
            ByteArrayOutputStream frame = new ByteArrayOutputStream(data.length + 6);
            int length = data.length + 1;
            while ((length & ~0x7F) != 0) {
                frame.write((length & 0x7F) | 0x80);
                length >>>= 7;
            }
            frame.write(length);
            frame.write(type);
            frame.write(data, 0, data.length);
            byte[] bytes = frame.toByteArray();
            out.write(bytes, 0, bytes.length);
            if (flush && out instanceof DataOutputStream) {
                ((DataOutputStream) out).flush();
            }
        }

        private DataOutput output() throws IOException {
            try {
                return (DataOutput) outputField.get(manager);
            } catch (IllegalAccessException e) {
                throw new IOException("cannot reach the output of " + manager.getClass().getName(), e);
            }
        }

        /** The network manager's output stream field (read each time: 1.3+ replaces it for encryption). */
        private static Field findOutput(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && DataOutput.class.isAssignableFrom(field.getType())) {
                        field.setAccessible(true);
                        return field;
                    }
                }
            }
            throw new IllegalStateException("no output stream field in " + type.getName());
        }
    }

    /** The chat line of a client chat packet (0x03) if it is a Chronus command, else null. */
    static String command(byte[] packet) {
        if (packet.length < 3 || packet[0] != 0x03) {
            return null;
        }
        String line = string(packet, 1);
        if (line == null) {
            return null;
        }
        String first = line.trim().split("\\s+")[0].toLowerCase();
        for (String command : Link.COMMANDS) {
            if (first.equals(command)) {
                return line;
            }
        }
        return null;
    }

    /** Whether a client packet is a plugin message (0xFA) on a Forge handshake channel. */
    static boolean isForgeHandshake(byte[] packet) {
        if (packet.length < 3 || (packet[0] & 0xFF) != 0xFA) {
            return false;
        }
        String channel = string(packet, 1);
        for (String forge : Link.FORGE_CHANNELS) {
            if (forge.equals(channel)) {
                return true;
            }
        }
        return false;
    }

    /** A pre-netty string (short length, UTF-16 chars) at {@code at}, or null if it does not fit. */
    private static String string(byte[] packet, int at) {
        int length = ((packet[at] & 0xFF) << 8) | (packet[at + 1] & 0xFF);
        if (at + 2 + length * 2 > packet.length) {
            return null;
        }
        return new String(packet, at + 2, length * 2, StandardCharsets.UTF_16BE);
    }

    /** The server's own reader and writer, called by reflection with {@link #INSIDE} set. */
    private static final class Original {
        private static final Map<Class<?>, Original> CACHE = Collections.synchronizedMap(new WeakHashMap<Class<?>, Original>());

        private final Method read;
        private final Method write;
        final int inputArg;

        private Original(Class<?> packetClass) {
            String owner = Type.getInternalName(packetClass);
            Method r = null;
            Method w = null;
            for (Method m : packetClass.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) {
                    continue;
                }
                String desc = Type.getMethodDescriptor(m);
                if (r == null && PacketTransformer.isRead(owner, desc)) {
                    r = m;
                } else if (w == null && PacketTransformer.isWrite(owner, desc)) {
                    w = m;
                }
            }
            if (r == null || w == null) {
                throw new IllegalStateException("packet reader/writer missing in " + packetClass.getName());
            }
            r.setAccessible(true);
            w.setAccessible(true);
            int input = -1;
            Class<?>[] params = r.getParameterTypes();
            for (int i = 0; i < params.length; i++) {
                if (params[i] == DataInputStream.class || params[i] == DataInput.class) {
                    input = i;
                }
            }
            this.read = r;
            this.write = w;
            this.inputArg = input;
        }

        static Original of(Class<?> packetClass) {
            Original original = CACHE.get(packetClass);
            if (original == null) {
                original = new Original(packetClass);
                CACHE.put(packetClass, original);
            }
            return original;
        }

        Object read(Object[] args) throws IOException {
            return call(read, args);
        }

        void write(Object[] args) throws IOException {
            call(write, args);
        }

        private static Object call(Method method, Object[] args) throws IOException {
            INSIDE.set(Boolean.TRUE);
            try {
                return method.invoke(null, args);
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause();
                if (cause instanceof IOException) {
                    throw (IOException) cause;
                }
                if (cause instanceof RuntimeException) {
                    throw (RuntimeException) cause;
                }
                if (cause instanceof Error) {
                    throw (Error) cause;
                }
                throw new IOException(cause);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            } finally {
                INSIDE.remove();
            }
        }
    }
}
