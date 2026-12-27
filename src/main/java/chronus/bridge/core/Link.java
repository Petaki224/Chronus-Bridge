package chronus.bridge.core;

/**
 * The link protocol between Chronus and the bridge. Chronus has the same constants
 * ({@code chronus.network.BridgeLink}); change both together.
 *
 * <pre>
 *   Chronus -> server:  greeting (once), then the client's bytes unchanged
 *     greeting = 0xC7 'C' 'H' 'R' 'O' 'N' 'U' 'S' VERSION
 *
 *   server -> Chronus:  frames
 *     frame    = varint length, byte type, data (length counts type + data)
 *     HELLO    = byte bridge link version; the first frame, sent as soon as the greeting is read
 *     PACKET   = one whole packet the server sends to the client
 *     CONSUMED = long: client bytes the server has read so far (counted after the greeting),
 *                sent right after the server's login packet and then after every packet it
 *                reads; each value is a packet boundary (none earlier: 1.3+ switches its
 *                streams to encryption during the login, and a report could land in the old one)
 *     COMMAND  = UTF-8 chat line that is a Chronus command (/server, /hub); the server never sees it
 *     FORWARD  = one whole client packet of the Forge handshake that arrived after this server's
 *                login: it belongs to the server the player is switching to
 * </pre>
 *
 * 0xC7 is no packet id in any pre-netty version, so a connection without the greeting is a
 * normal connection.
 */
final class Link {

    static final int VERSION = 1;

    static final byte[] GREETING = {(byte) 0xC7, 'C', 'H', 'R', 'O', 'N', 'U', 'S', VERSION};

    static final int HELLO = 0;
    static final int PACKET = 1;
    static final int CONSUMED = 2;
    static final int COMMAND = 3;
    static final int FORWARD = 4;

    /** Chat lines starting with one of these words go to Chronus instead of the server. */
    static final String[] COMMANDS = {"/server", "/hub"};

    /** Plugin channels of the Forge handshake: "Forge" (1.2.5), "FML" (1.3 on). */
    static final String[] FORGE_CHANNELS = {"Forge", "FML"};

    private Link() {
    }
}
