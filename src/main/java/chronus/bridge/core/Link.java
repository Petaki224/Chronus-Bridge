package chronus.bridge.core;

import java.io.ByteArrayOutputStream;

/**
 * The link protocol between Chronus and the bridge: its constants and how a frame is encoded.
 * Chronus has the same constants ({@code chronus.network.BridgeLink}); change both together.
 *
 * <pre>
 *   Chronus -> server:  greeting (once), then the client's bytes unchanged
 *     greeting = 0xC7 'C' 'H' 'R' 'O' 'N' 'U' 'S' 1
 *
 *   server -> Chronus:  frames
 *     frame    = varint length, byte type, data (length counts type + data)
 *     HELLO    = byte bridge link version; the first frame, sent as soon as the greeting is read
 *     PACKET   = one whole packet the server sends to the client
 *     CONSUMED = long: client bytes the server has read so far (counted after the greeting),
 *                sent right after the server's login packet and then after every packet it
 *                reads; each value is a packet boundary (none earlier: 1.3+ switches its
 *                streams to encryption during the login, and a report could land in the old one)
 *     COMMAND  = UTF-8 chat line that is a Chronus command (/server, /hub, /staff), or the chat
 *                line taken out after "capture" (see below); the server never sees it
 *     FORWARD  = one whole client packet of the Forge handshake that arrived after this server's
 *                login: it belongs to the server the player is switching to
 *
 *   Chronus -> bridge, inside the client's stream: a plugin message on channel "Chronus"
 *     "capture"   = the next chat line is the answer to a password prompt: send it as COMMAND
 *     "nocapture" = the prompt ended: the next chat line goes to the server again
 *     The bridge takes both out. Other "Chronus" messages (for the server's plugins) pass.
 * </pre>
 *
 * 0xC7 is no packet id in any pre-netty version, so a connection without the greeting is a
 * normal connection.
 */
final class Link {

    /**
     * The link version this bridge speaks, sent in HELLO. 2 added /staff and "capture"; Chronus
     * 0.1.0 only knows 1 and says to update it.
     */
    static final int VERSION = 2;

    /** The greeting stays the one of version 1, which every Chronus sends. */
    static final byte[] GREETING = {(byte) 0xC7, 'C', 'H', 'R', 'O', 'N', 'U', 'S', 1};

    static final int HELLO = 0;
    static final int PACKET = 1;
    static final int CONSUMED = 2;
    static final int COMMAND = 3;
    static final int FORWARD = 4;

    /** Chat lines starting with one of these words go to Chronus instead of the server. */
    static final String[] COMMANDS = {"/server", "/hub", "/staff"};

    /** The plugin channel of Chronus, and the two messages on it that are for the bridge. */
    static final String CHANNEL = "Chronus";
    static final String CAPTURE = "capture";
    static final String NO_CAPTURE = "nocapture";

    /** Plugin channels of the Forge handshake: "Forge" (1.2.5), "FML" (1.3 on). */
    static final String[] FORGE_CHANNELS = {"Forge", "FML"};

    private Link() {
    }

    /** One frame: varint length (type + data), type, data. */
    static byte[] frame(int type, byte[] data) {
        ByteArrayOutputStream frame = new ByteArrayOutputStream(data.length + 6);
        int length = data.length + 1;
        while ((length & ~0x7F) != 0) {
            frame.write((length & 0x7F) | 0x80);
            length >>>= 7;
        }
        frame.write(length);
        frame.write(type);
        frame.write(data, 0, data.length);
        return frame.toByteArray();
    }

    /** A long as 8 bytes, big-endian (the data of CONSUMED). */
    static byte[] longBytes(long value) {
        byte[] bytes = new byte[8];
        for (int i = 7; i >= 0; i--) {
            bytes[i] = (byte) value;
            value >>>= 8;
        }
        return bytes;
    }
}
