package testserver;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * A small stand-in for a pre-netty server's packet class, with the same method shapes as
 * {@code Packet} in 1.2.5: a static reader that returns a packet and takes the stream and a
 * boolean, and a static writer that takes a packet and the stream. The tests load it through
 * {@code chronus.bridge.core.TestServer}, which patches it like the bridge patches a real server.
 */
public class Packet {

    public final int id;
    /** The bytes after the id. */
    public final byte[] payload;

    public Packet(int id, byte[] payload) {
        this.id = id;
        this.payload = payload;
    }

    /** The packet reader. Knows only the packets the tests use. */
    public static Packet read(DataInputStream in, boolean server) throws IOException {
        int id = in.read();
        if (id < 0) {
            return null;
        }
        ByteArrayOutputStream payload = new ByteArrayOutputStream();
        DataOutputStream copy = new DataOutputStream(payload);
        switch (id) {
            case 0x00: // keep alive: int
            case 0x01: // login: int (the protocol version, cut short for the tests)
                copy.writeInt(in.readInt());
                break;
            case 0x03: // chat: string
                copyString(in, copy);
                break;
            case 0xFA: // plugin message: channel string, short length, data
                copyString(in, copy);
                byte[] data = new byte[in.readShort()];
                in.readFully(data);
                copy.writeShort(data.length);
                copy.write(data);
                break;
            default:
                throw new IOException("unknown packet id " + id);
        }
        return new Packet(id, payload.toByteArray());
    }

    /** The packet writer. */
    public static void write(Packet packet, DataOutputStream out) throws IOException {
        out.write(packet.id);
        out.write(packet.payload);
    }

    private static void copyString(DataInputStream in, DataOutputStream out) throws IOException {
        short length = in.readShort();
        out.writeShort(length);
        for (int i = 0; i < length; i++) {
            out.writeChar(in.readChar());
        }
    }
}
