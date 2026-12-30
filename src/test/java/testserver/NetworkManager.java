package testserver;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * A small stand-in for a pre-netty server's network manager: one per connection, the only class
 * that calls both the packet reader and the packet writer. The bridge finds it by that.
 */
public class NetworkManager {

    private final DataInputStream input;
    private final DataOutputStream output;

    public NetworkManager(InputStream in, OutputStream out) {
        this.input = new DataInputStream(in);
        this.output = new DataOutputStream(out);
    }

    public Packet readPacket() throws IOException {
        return Packet.read(input, true);
    }

    public void sendPacket(Packet packet) throws IOException {
        Packet.write(packet, output);
        output.flush();
    }
}
