package chronus.bridge.core;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static chronus.bridge.core.BridgeTest.concat;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CountingInputTest {

    private static CountingInput input(byte[] bytes) {
        return new CountingInput(new ByteArrayInputStream(bytes), 0);
    }

    private static byte[] readAll(CountingInput in) throws IOException {
        byte[] buffer = new byte[64];
        int n = 0;
        for (int b; (b = in.read()) >= 0; ) {
            buffer[n++] = (byte) b;
        }
        return java.util.Arrays.copyOf(buffer, n);
    }

    @Test
    void takesTheGreetingOut() throws IOException {
        CountingInput in = input(concat(Link.GREETING, new byte[] {5, 6}));
        assertTrue(in.readGreeting(Link.GREETING));
        assertEquals(0, in.count(), "the greeting is not counted");
        assertArrayEquals(new byte[] {5, 6}, readAll(in));
        assertEquals(2, in.count());
    }

    @Test
    void putsBackWhatIsNotTheGreeting() throws IOException {
        byte[] client = {(byte) 0xC7, 'C', 'H', 'x', 1, 2};
        CountingInput in = input(client);
        assertFalse(in.readGreeting(Link.GREETING));
        assertArrayEquals(client, readAll(in), "the server reads every byte as sent");
        assertEquals(client.length, in.count());
    }

    @Test
    void putsBackAShortConnection() throws IOException {
        CountingInput in = input(new byte[] {(byte) 0xC7, 'C'});
        assertFalse(in.readGreeting(Link.GREETING));
        assertArrayEquals(new byte[] {(byte) 0xC7, 'C'}, readAll(in));
    }

    @Test
    void readsPutBackBytesIntoABuffer() throws IOException {
        CountingInput in = input(new byte[] {0x02, 'a', 'b', 'c'});
        assertFalse(in.readGreeting(Link.GREETING));
        byte[] buffer = new byte[4];
        int n = in.read(buffer, 0, 4);
        assertEquals(1, n, "first the put-back byte");
        assertEquals(3, in.read(buffer, 1, 3));
        assertArrayEquals(new byte[] {0x02, 'a', 'b', 'c'}, buffer);
        assertEquals(4, in.count());
    }

    @Test
    void capturesOnePacket() throws IOException {
        CountingInput in = input(new byte[] {1, 2, 3, 4});
        in.read();
        in.startCapture();
        in.read();
        in.read(new byte[2], 0, 2);
        assertArrayEquals(new byte[] {2, 3, 4}, in.endCapture());
    }

    @Test
    void keepsCountingAcrossStreams() throws IOException {
        CountingInput in = new CountingInput(new ByteArrayInputStream(new byte[] {1}), 10);
        in.read();
        assertEquals(11, in.count());
    }
}
