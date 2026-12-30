package chronus.bridge.core;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;

/**
 * The bridge's state for one connection (one network manager of the server). On the first
 * read it looks for Chronus's greeting; from then on, for a Chronus connection, it frames every
 * packet the server writes and reports how far the server has read (see {@link Link}).
 */
final class Connection {

    /**
     * Weak: the {@link Bridge}'s map is keyed by the manager, and a strong reference from here
     * would keep the key, and with it every closed connection, in memory for good.
     */
    private final WeakReference<Object> manager;
    private final Field outputField;
    private CountingInput counter;
    private DataInputStream data;
    private Object source;
    private boolean decided;
    private volatile boolean framed;
    private volatile boolean loggedIn;
    /** Client bytes read up to the end of the last whole packet. */
    private volatile long boundary;
    /** Chronus said "capture": the next chat line goes to Chronus (reader thread only). */
    private boolean capturing;

    Connection(Object manager) {
        this.manager = new WeakReference<Object>(manager);
        this.outputField = findOutput(manager.getClass());
    }

    /** Whether this is a connection from Chronus (known after the first read). */
    boolean framed() {
        return framed;
    }

    /** Reads one packet for the server; on a Chronus link, takes out commands, captured lines and reports the boundary. */
    Object read(OriginalCode original, Object[] args) throws IOException {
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
                send(output(), Link.HELLO, new byte[] {Link.VERSION}, true);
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
            String capture = ClientPackets.captureMessage(bytes);
            String line = capturing ? ClientPackets.chatLine(bytes) : null;
            String command = ClientPackets.command(bytes);
            if (capture != null) {
                capturing = capture.equals(Link.CAPTURE);
            } else if (line != null) {
                // The answer to a password prompt: only Chronus gets it.
                capturing = false;
                send(output(), Link.COMMAND, line.getBytes(StandardCharsets.UTF_8), false);
            } else if (command != null) {
                send(output(), Link.COMMAND, command.getBytes(StandardCharsets.UTF_8), false);
            } else if (ClientPackets.isForgeHandshake(bytes)) {
                send(output(), Link.FORWARD, bytes, false);
            } else {
                report();
                return packet;
            }
            report(); // the taken-out packet was read too: its end is a boundary as well
        }
    }

    /** Writes one packet of the server as a frame; {@code args} are the packet and the stream. */
    void write(OriginalCode original, Object[] args) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        original.write(new Object[] {args[0], new DataOutputStream(bytes)});
        byte[] packet = bytes.toByteArray();
        DataOutput out = (DataOutput) args[1];
        send(out, Link.PACKET, packet, false);
        if (packet.length > 0 && packet[0] == 0x01 && !loggedIn) {
            // The server's login: the player is in game from here on. Report where the reader
            // stands, so Chronus has a boundary even if the client sends nothing after this.
            loggedIn = true;
            send(out, Link.CONSUMED, Link.longBytes(boundary), true);
        }
    }

    private void report() throws IOException {
        send(output(), Link.CONSUMED, Link.longBytes(counter.count()), true);
    }

    /**
     * Writes one frame in a single write call: DataOutputStream.write is synchronized, so a
     * frame from the reader thread never lands inside one from the writer thread.
     */
    private static void send(DataOutput out, int type, byte[] data, boolean flush) throws IOException {
        byte[] frame = Link.frame(type, data);
        out.write(frame, 0, frame.length);
        if (flush && out instanceof DataOutputStream) {
            ((DataOutputStream) out).flush();
        }
    }

    /**
     * The network manager's output stream, read each time: 1.3+ replaces it for encryption. Only
     * called while the server is reading from this connection, so the manager is still there.
     */
    private DataOutput output() throws IOException {
        Object owner = manager.get();
        if (owner == null) {
            throw new IOException("the connection is closed");
        }
        try {
            return (DataOutput) outputField.get(owner);
        } catch (IllegalAccessException e) {
            throw new IOException("cannot reach the output of " + owner.getClass().getName(), e);
        }
    }

    /** The network manager's output stream field. */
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
