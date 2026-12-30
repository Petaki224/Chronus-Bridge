package chronus.bridge.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static chronus.bridge.core.BridgeTest.chat;
import static chronus.bridge.core.BridgeTest.pluginMessage;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientPacketsTest {

    @Test
    void findsChronusCommands() throws Exception {
        assertEquals("/server tekkit", ClientPackets.command(chat("/server tekkit")));
        assertEquals("/hub", ClientPackets.command(chat("/hub")));
        assertEquals("/staff login", ClientPackets.command(chat("/staff login")));
        assertEquals("/SERVER hub", ClientPackets.command(chat("/SERVER hub")), "any case");
        assertEquals("  /server hub", ClientPackets.command(chat("  /server hub")), "leading spaces");
    }

    @Test
    void leavesOtherChatAlone() throws Exception {
        assertNull(ClientPackets.command(chat("hello")));
        assertNull(ClientPackets.command(chat("/servers")), "only whole words");
        assertNull(ClientPackets.command(chat("/spawn")));
        assertNull(ClientPackets.command(chat("")));
    }

    @Test
    void ignoresOtherPacketsAndCutOffBytes() throws Exception {
        assertNull(ClientPackets.command(new byte[] {0x00, 0, 0, 0, 1}), "keep alive");
        byte[] cut = chat("/server tekkit");
        assertNull(ClientPackets.command(Arrays.copyOf(cut, cut.length - 1)), "string longer than the packet");
        assertNull(ClientPackets.command(new byte[] {0x03}), "too short");
    }

    @Test
    void findsTheForgeHandshake() throws Exception {
        assertTrue(ClientPackets.isForgeHandshake(pluginMessage("FML", new byte[] {1})), "FML (1.3 on)");
        assertTrue(ClientPackets.isForgeHandshake(pluginMessage("Forge", new byte[] {1})), "Forge (1.2.5)");
    }

    @Test
    void leavesOtherPluginMessagesAlone() throws Exception {
        assertFalse(ClientPackets.isForgeHandshake(pluginMessage("MC|Brand", new byte[] {1})));
        assertFalse(ClientPackets.isForgeHandshake(pluginMessage("fml", new byte[] {1})), "channel names are exact");
        assertFalse(ClientPackets.isForgeHandshake(chat("FML")));
    }

    @Test
    void findsTheCaptureMessages() throws Exception {
        assertEquals("capture", ClientPackets.captureMessage(pluginMessage("Chronus", "capture".getBytes("UTF-8"))));
        assertEquals("nocapture", ClientPackets.captureMessage(pluginMessage("Chronus", "nocapture".getBytes("UTF-8"))));
        assertNull(ClientPackets.captureMessage(pluginMessage("Chronus", "0123 state 1 0 0".getBytes("UTF-8"))), "for the server's plugins");
        assertNull(ClientPackets.captureMessage(pluginMessage("chronus", "capture".getBytes("UTF-8"))), "channel names are exact");
        assertNull(ClientPackets.captureMessage(pluginMessage("MC|Brand", "capture".getBytes("UTF-8"))));
        assertNull(ClientPackets.captureMessage(chat("capture")));
        byte[] cut = pluginMessage("Chronus", "capture".getBytes("UTF-8"));
        assertNull(ClientPackets.captureMessage(Arrays.copyOf(cut, cut.length - 1)), "cut off");
    }

    @Test
    void readsAnyChatLine() throws Exception {
        assertEquals("Geheim 123", ClientPackets.chatLine(chat("Geheim 123")));
        assertNull(ClientPackets.chatLine(pluginMessage("Chronus", new byte[] {1})));
    }
}
