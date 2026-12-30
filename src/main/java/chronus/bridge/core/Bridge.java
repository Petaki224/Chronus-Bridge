package chronus.bridge.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The hooks the patched server code calls (see {@link PacketTransformer}):
 *
 * <ol>
 *   <li>The network manager calls {@link #enter} right before it calls the packet reader or
 *       writer, so the bridge knows which connection the call is for.</li>
 *   <li>The reader and writer then ask {@link #active()} whether to hand the call over, and if
 *       so call {@link #read} or {@link #write} instead of running their own code.</li>
 * </ol>
 *
 * For a connection from Chronus, its {@link Connection} frames what the server writes and
 * reports what it reads (see {@link Link}); any other connection runs the server's own code
 * untouched.
 */
public final class Bridge {

    /**
     * The network manager whose reader or writer is about to be called on this thread. Set by
     * {@link #enter} and cleared by the hook right after it, so a later call on this thread that
     * did not come through {@link #enter} is never taken for that connection.
     */
    private static final ThreadLocal<Object> CURRENT = new ThreadLocal<Object>();

    /**
     * One entry per network manager. The keys are weak and a {@link Connection} holds its
     * manager only weakly as well, so an entry disappears once the server has let go of a closed
     * connection.
     */
    private static final Map<Object, Connection> CONNECTIONS =
            Collections.synchronizedMap(new WeakHashMap<Object, Connection>());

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
        if (OriginalCode.running()) {
            return false; // the bridge itself is calling the server's own code
        }
        Object manager = CURRENT.get();
        if (manager == null) {
            return false;
        }
        Connection connection = CONNECTIONS.get(manager);
        if (connection == null || connection.framed()) {
            return true; // read() or write() clears CURRENT
        }
        CURRENT.remove();
        return false;
    }

    /** The packet reader, for a connection handed to the bridge: {@code args} are its arguments. */
    public static Object read(Class<?> packetClass, Object[] args) throws IOException {
        Object manager = CURRENT.get();
        CURRENT.remove();
        OriginalCode original = OriginalCode.of(packetClass);
        if (manager == null || original.inputArg < 0 || !(args[original.inputArg] instanceof InputStream)) {
            return original.read(args);
        }
        return connection(manager).read(original, args);
    }

    /** The packet writer, for a connection handed to the bridge: {@code args} are the packet and the stream. */
    public static void write(Class<?> packetClass, Object[] args) throws IOException {
        Object manager = CURRENT.get();
        CURRENT.remove();
        OriginalCode original = OriginalCode.of(packetClass);
        Connection connection = manager == null ? null : CONNECTIONS.get(manager);
        if (connection == null || !connection.framed()) {
            original.write(args);
            return;
        }
        connection.write(original, args);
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
}
