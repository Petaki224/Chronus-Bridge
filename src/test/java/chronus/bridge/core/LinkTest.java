package chronus.bridge.core;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LinkTest {

    @Test
    void frameWithoutDataIsLengthAndType() {
        assertArrayEquals(new byte[] {1, Link.HELLO}, Link.frame(Link.HELLO, new byte[0]));
    }

    @Test
    void lengthIsAVarint() {
        byte[] data = new byte[127]; // length 128 with the type: two varint bytes
        byte[] frame = Link.frame(Link.PACKET, data);
        assertEquals((byte) 0x80, frame[0]);
        assertEquals(0x01, frame[1]);
        assertEquals(Link.PACKET, frame[2]);
        assertEquals(3 + 127, frame.length);

        byte[] longer = Link.frame(Link.PACKET, new byte[300]); // 301 = 0x12D
        assertEquals((byte) 0xAD, longer[0]);
        assertEquals(0x02, longer[1]);
    }

    @Test
    void frameKeepsTheData() {
        byte[] data = {9, 8, 7};
        byte[] frame = Link.frame(Link.COMMAND, data);
        assertArrayEquals(data, Arrays.copyOfRange(frame, 2, frame.length));
    }

    @Test
    void longBytesAreBigEndian() {
        assertArrayEquals(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}, Link.longBytes(0x0102030405060708L));
        assertArrayEquals(new byte[8], Link.longBytes(0));
    }

    @Test
    void greetingStartsWithAByteThatIsNoPacketId() {
        assertEquals((byte) 0xC7, Link.GREETING[0]);
        assertEquals(1, Link.GREETING[Link.GREETING.length - 1], "the greeting of version 1, which every Chronus sends");
        assertEquals(2, Link.VERSION);
    }
}
