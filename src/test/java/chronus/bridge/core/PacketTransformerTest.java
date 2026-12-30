package chronus.bridge.core;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the transformer recognizes the packet reader and writer, by shape, in 1.2.5 and 1.6.4. */
class PacketTransformerTest {

    @Test
    void recognizesThePacketReader() {
        assertTrue(PacketTransformer.isRead("net/minecraft/server/Packet",
                "(Ljava/io/DataInputStream;Z)Lnet/minecraft/server/Packet;"), "1.2.5");
        assertTrue(PacketTransformer.isRead("ey",
                "(Llq;Ljava/io/DataInput;ZLjava/net/Socket;)Ley;"), "1.6.4, obfuscated");
    }

    @Test
    void doesNotTakeOtherMethodsForTheReader() {
        assertFalse(PacketTransformer.isRead("Packet", "(Ljava/io/DataInputStream;)LPacket;"), "no boolean");
        assertFalse(PacketTransformer.isRead("Packet", "(Ljava/io/InputStream;Z)LPacket;"), "no data stream");
        assertFalse(PacketTransformer.isRead("Packet", "(Ljava/io/DataInputStream;Z)LOther;"), "returns another class");
    }

    @Test
    void recognizesThePacketWriter() {
        assertTrue(PacketTransformer.isWrite("net/minecraft/server/Packet",
                "(Lnet/minecraft/server/Packet;Ljava/io/DataOutputStream;)V"), "1.2.5");
        assertTrue(PacketTransformer.isWrite("ey", "(Ley;Ljava/io/DataOutput;)V"), "1.6.4");
    }

    @Test
    void doesNotTakeOtherMethodsForTheWriter() {
        assertFalse(PacketTransformer.isWrite("Packet", "(LOther;Ljava/io/DataOutputStream;)V"), "another class");
        assertFalse(PacketTransformer.isWrite("Packet", "(LPacket;Ljava/io/DataOutputStream;)Z"), "returns something");
        assertFalse(PacketTransformer.isWrite("Packet", "(LPacket;)V"), "no stream");
    }

    @Test
    void skipsTheJdkAndTheBridge() {
        assertTrue(PacketTransformer.skip("java/io/DataInputStream"));
        assertTrue(PacketTransformer.skip("sun/misc/Unsafe"));
        assertTrue(PacketTransformer.skip("chronus/bridge/core/Bridge"));
        assertFalse(PacketTransformer.skip("net/minecraft/server/Packet"));
        assertFalse(PacketTransformer.skip("ey"));
    }

    @Test
    void findsBytes() {
        byte[] haystack = "abc java/io/DataInput xyz".getBytes(StandardCharsets.US_ASCII);
        assertTrue(PacketTransformer.contains(haystack, "java/io/Data".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(PacketTransformer.contains(haystack, "java/io/Object".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(PacketTransformer.contains(new byte[2], new byte[3]));
    }
}
