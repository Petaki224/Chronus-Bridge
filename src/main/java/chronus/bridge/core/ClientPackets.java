package chronus.bridge.core;

import java.nio.charset.StandardCharsets;

/**
 * Recognizes the client packets that a Chronus connection takes out before the server sees
 * them: Chronus commands in chat, the Forge handshake and Chronus's "capture" messages (see
 * {@link Link}). Works on the raw bytes of one packet, as the server's reader read them.
 */
final class ClientPackets {

    private ClientPackets() {
    }

    /** The chat line of a client chat packet (0x03) if it is a Chronus command, else null. */
    static String command(byte[] packet) {
        String line = chatLine(packet);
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

    /** The line of a client chat packet (0x03), else null. */
    static String chatLine(byte[] packet) {
        if (packet.length < 3 || packet[0] != 0x03) {
            return null;
        }
        return string(packet, 1);
    }

    /** Whether a client packet is a plugin message (0xFA) on a Forge handshake channel. */
    static boolean isForgeHandshake(byte[] packet) {
        String channel = channel(packet);
        for (String forge : Link.FORGE_CHANNELS) {
            if (forge.equals(channel)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@link Link#CAPTURE} or {@link Link#NO_CAPTURE} if the packet is that plugin message on
     * {@link Link#CHANNEL}; null for any other packet, other Chronus messages included.
     */
    static String captureMessage(byte[] packet) {
        if (!Link.CHANNEL.equals(channel(packet))) {
            return null;
        }
        int at = 1 + 2 + Link.CHANNEL.length() * 2;
        if (at + 2 > packet.length) {
            return null;
        }
        int length = ((packet[at] & 0xFF) << 8) | (packet[at + 1] & 0xFF);
        if (at + 2 + length != packet.length) {
            return null;
        }
        String data = new String(packet, at + 2, length, StandardCharsets.UTF_8);
        return data.equals(Link.CAPTURE) || data.equals(Link.NO_CAPTURE) ? data : null;
    }

    /** The channel of a plugin message (0xFA), else null. */
    private static String channel(byte[] packet) {
        if (packet.length < 3 || (packet[0] & 0xFF) != 0xFA) {
            return null;
        }
        return string(packet, 1);
    }

    /** A pre-netty string (short length, UTF-16 chars) at {@code at}, or null if it does not fit. */
    private static String string(byte[] packet, int at) {
        int length = ((packet[at] & 0xFF) << 8) | (packet[at + 1] & 0xFF);
        if (at + 2 + length * 2 > packet.length) {
            return null;
        }
        return new String(packet, at + 2, length * 2, StandardCharsets.UTF_16BE);
    }
}
