package chronus.bridge.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The bridge from start to end: stand-in server classes, patched by the real
 * {@link PacketTransformer}, read and write through {@link Bridge}.
 */
class BridgeTest {

    private TestServer server;

    @BeforeEach
    void load() throws Exception {
        server = new TestServer();
    }

    @Test
    void patchesThePacketClassAndTheNetworkManager() {
        assertEquals(2, server.patched.size(), "patched: " + server.patched);
        assertTrue(server.patched.contains("testserver.Packet"));
        assertTrue(server.patched.contains("testserver.NetworkManager"));
    }

    @Test
    void leavesAConnectionWithoutTheGreetingAlone() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(chat("hello"), out);

        Object packet = server.read(manager);
        assertEquals(0x03, server.id(packet));
        assertArrayEquals(Arrays.copyOfRange(chat("hello"), 1, chat("hello").length), server.payload(packet));

        server.send(manager, server.packet(0x00, intBytes(42)));
        assertArrayEquals(concat(new byte[] {0x00}, intBytes(42)), out.toByteArray(), "written unframed");
    }

    @Test
    void framesAChronusConnectionAndTakesOutCommands() throws Exception {
        byte[] login = concat(new byte[] {0x01}, intBytes(29));
        byte[] command = chat("/server tekkit");
        byte[] hello = chat("hi");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(concat(Link.GREETING, login, command, hello), out);

        // The client's login reaches the server; the bridge says hello at once.
        assertEquals(0x01, server.id(server.read(manager)));
        List<Frame> frames = frames(out.toByteArray());
        assertEquals(1, frames.size());
        assertFrame(frames.get(0), Link.HELLO, new byte[] {Link.VERSION});

        // The server's login goes out framed, followed by where the reader stands.
        byte[] serverLogin = concat(new byte[] {0x01}, intBytes(7));
        server.send(manager, server.packet(0x01, intBytes(7)));
        frames = frames(out.toByteArray());
        assertEquals(3, frames.size());
        assertFrame(frames.get(1), Link.PACKET, serverLogin);
        assertFrame(frames.get(2), Link.CONSUMED, Link.longBytes(login.length));

        // The command goes to Chronus, not to the server: the server's next packet is "hi".
        Object next = server.read(manager);
        assertEquals(0x03, server.id(next));
        assertArrayEquals(Arrays.copyOfRange(hello, 1, hello.length), server.payload(next));
        frames = frames(out.toByteArray());
        assertEquals(6, frames.size());
        assertFrame(frames.get(3), Link.COMMAND, "/server tekkit".getBytes(StandardCharsets.UTF_8));
        assertFrame(frames.get(4), Link.CONSUMED, Link.longBytes(login.length + command.length));
        assertFrame(frames.get(5), Link.CONSUMED, Link.longBytes(login.length + command.length + hello.length));
    }

    @Test
    void forwardsAForgeHandshakeThatArrivesAfterTheLogin() throws Exception {
        byte[] login = concat(new byte[] {0x01}, intBytes(29));
        byte[] forge = pluginMessage("FML", new byte[] {1, 2, 3});
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(concat(Link.GREETING, login, forge, chat("hi")), out);

        server.read(manager);
        server.send(manager, server.packet(0x01, intBytes(7)));
        assertEquals(0x03, server.id(server.read(manager)));

        List<Frame> frames = frames(out.toByteArray());
        assertFrame(frames.get(3), Link.FORWARD, forge);
    }

    /** After "capture" the next chat line goes to Chronus only; "nocapture" ends that; both are taken out. */
    @Test
    void capturesTheAnswerToAPasswordPrompt() throws Exception {
        byte[] login = concat(new byte[] {0x01}, intBytes(29));
        byte[] capture = pluginMessage(Link.CHANNEL, Link.CAPTURE.getBytes(StandardCharsets.UTF_8));
        byte[] password = chat("Geheim123");
        byte[] state = pluginMessage(Link.CHANNEL, "key state 1 0 1".getBytes(StandardCharsets.UTF_8));
        byte[] noCapture = pluginMessage(Link.CHANNEL, Link.NO_CAPTURE.getBytes(StandardCharsets.UTF_8));
        byte[] notAPassword = chat("hello");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(concat(Link.GREETING, login, capture, password, state, capture, noCapture, notAPassword), out);

        server.read(manager);
        server.send(manager, server.packet(0x01, intBytes(7)));

        // The server's next packets: the message for its plugins, then "hello". Never the password.
        Object first = server.read(manager);
        assertEquals(0xFA, server.id(first));
        assertArrayEquals(Arrays.copyOfRange(state, 1, state.length), server.payload(first));
        Object second = server.read(manager);
        assertEquals(0x03, server.id(second));
        assertArrayEquals(Arrays.copyOfRange(notAPassword, 1, notAPassword.length), server.payload(second));

        List<Frame> frames = frames(out.toByteArray());
        long at = login.length;
        assertFrame(frames.get(3), Link.CONSUMED, Link.longBytes(at += capture.length));
        assertFrame(frames.get(4), Link.COMMAND, "Geheim123".getBytes(StandardCharsets.UTF_8));
        assertFrame(frames.get(5), Link.CONSUMED, Link.longBytes(at += password.length));
        assertFrame(frames.get(6), Link.CONSUMED, Link.longBytes(at += state.length));
        assertFrame(frames.get(7), Link.CONSUMED, Link.longBytes(at += capture.length));
        assertFrame(frames.get(8), Link.CONSUMED, Link.longBytes(at += noCapture.length));
        assertFrame(frames.get(9), Link.CONSUMED, Link.longBytes(at += notAPassword.length));
        assertEquals(10, frames.size());
    }

    /**
     * The memory leak of 0.1.0: the bridge kept every connection it had seen. Once the server
     * lets go of a network manager, the bridge must not keep it alive.
     */
    @Test
    void forgetsAConnectionOnceTheServerDropsIt() throws Exception {
        WeakReference<Object> manager = useAndDropChronusConnection();
        for (int i = 0; i < 50 && manager.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull(manager.get(), "the bridge still holds the network manager of a closed connection");
    }

    /** Uses a connection in a method of its own, so no local variable keeps the manager. */
    private WeakReference<Object> useAndDropChronusConnection() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(concat(Link.GREETING, concat(new byte[] {0x01}, intBytes(29)), chat("hi")), out);
        server.read(manager);
        server.send(manager, server.packet(0x01, intBytes(7)));
        server.read(manager);
        return new WeakReference<Object>(manager);
    }

    /**
     * A packet written on this thread without the network manager (so without Bridge.enter) is
     * not taken for the Chronus connection this thread used before.
     */
    @Test
    void doesNotFrameAWriteThatDidNotComeThroughTheNetworkManager() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Object manager = server.manager(concat(Link.GREETING, concat(new byte[] {0x01}, intBytes(29))), out);
        server.read(manager);
        server.send(manager, server.packet(0x01, intBytes(7)));

        ByteArrayOutputStream direct = new ByteArrayOutputStream();
        server.writeDirectly(server.packet(0x00, intBytes(5)), direct);
        assertArrayEquals(concat(new byte[] {0x00}, intBytes(5)), direct.toByteArray());
    }

    // ---------------------------------------------------------------- helpers

    static byte[] chat(String line) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(0x03);
        out.writeShort(line.length());
        out.writeChars(line);
        return bytes.toByteArray();
    }

    static byte[] pluginMessage(String channel, byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.write(0xFA);
        out.writeShort(channel.length());
        out.writeChars(channel);
        out.writeShort(data.length);
        out.write(data);
        return bytes.toByteArray();
    }

    private static byte[] intBytes(int value) {
        return new byte[] {(byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    private static final class Frame {
        final int type;
        final byte[] data;

        Frame(int type, byte[] data) {
            this.type = type;
            this.data = data;
        }
    }

    /** Splits what the server wrote into frames (varint length, type, data). */
    private static List<Frame> frames(byte[] bytes) {
        List<Frame> frames = new ArrayList<Frame>();
        int at = 0;
        while (at < bytes.length) {
            int length = 0;
            int shift = 0;
            int b;
            do {
                b = bytes[at++] & 0xFF;
                length |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0);
            frames.add(new Frame(bytes[at] & 0xFF, Arrays.copyOfRange(bytes, at + 1, at + length)));
            at += length;
        }
        return frames;
    }

    private static void assertFrame(Frame frame, int type, byte[] data) {
        assertEquals(type, frame.type, "frame type");
        assertArrayEquals(data, frame.data, "frame data");
    }
}
