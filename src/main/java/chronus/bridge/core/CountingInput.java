package chronus.bridge.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Wraps the server's input stream: counts the bytes the packet reader takes, can keep a copy
 * of one packet's bytes, and can look at the first bytes of a connection for Chronus's greeting
 * and put them back when it is not there.
 */
final class CountingInput extends InputStream {

    private final InputStream in;
    private long count;
    private byte[] pushedBack = new byte[0];
    private int pushedAt;
    private ByteArrayOutputStream capture;

    CountingInput(InputStream in, long count) {
        this.in = in;
        this.count = count;
    }

    long count() {
        return count;
    }

    void resetCount() {
        count = 0;
    }

    void startCapture() {
        capture = new ByteArrayOutputStream(64);
    }

    byte[] endCapture() {
        byte[] bytes = capture.toByteArray();
        capture = null;
        return bytes;
    }

    /**
     * Reads as much of {@code greeting} as matches. On a full match it is consumed and true is
     * returned; otherwise the bytes read are put back, so the server reads them as usual.
     */
    boolean readGreeting(byte[] greeting) throws IOException {
        byte[] seen = new byte[greeting.length];
        int n = 0;
        while (n < greeting.length) {
            int b = in.read();
            if (b < 0) {
                break;
            }
            seen[n++] = (byte) b;
            if ((byte) b != greeting[n - 1]) {
                break;
            }
        }
        if (n == greeting.length && seen[n - 1] == greeting[n - 1]) {
            return true;
        }
        pushedBack = java.util.Arrays.copyOf(seen, n);
        pushedAt = 0;
        return false;
    }

    @Override
    public int read() throws IOException {
        int b = pushedAt < pushedBack.length ? pushedBack[pushedAt++] & 0xFF : in.read();
        if (b >= 0) {
            count++;
            if (capture != null) {
                capture.write(b);
            }
        }
        return b;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        int n;
        if (pushedAt < pushedBack.length) {
            n = Math.min(length, pushedBack.length - pushedAt);
            System.arraycopy(pushedBack, pushedAt, buffer, offset, n);
            pushedAt += n;
        } else {
            n = in.read(buffer, offset, length);
        }
        if (n > 0) {
            count += n;
            if (capture != null) {
                capture.write(buffer, offset, n);
            }
        }
        return n;
    }

    @Override
    public int available() throws IOException {
        return (pushedBack.length - pushedAt) + in.available();
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
