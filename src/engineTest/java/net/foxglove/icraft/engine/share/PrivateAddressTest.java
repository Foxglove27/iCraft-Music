package net.foxglove.icraft.engine.share;

import org.junit.jupiter.api.Test;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** File sharing is private-network-only by default; this decides what counts as private. */
class PrivateAddressTest {

    @Test
    void privateRanges() throws Exception {
        for (String ip : new String[]{"10.0.0.1", "172.16.0.1", "172.31.255.254", "192.168.1.5", "127.0.0.1",
                "169.254.1.1", "::1", "fe80::1", "fd00::1"}) {
            assertTrue(PrivateAddress.isPrivate(InetAddress.getByName(ip)), ip);
        }
    }

    @Test
    void publicAddresses() throws Exception {
        for (String ip : new String[]{"8.8.8.8", "172.32.0.1", "192.169.0.1", "2001:4860:4860::8888"}) {
            assertFalse(PrivateAddress.isPrivate(InetAddress.getByName(ip)), ip);
        }
        assertFalse(PrivateAddress.isPrivate((InetAddress) null));
    }

    @Test
    void ipv4WrittenAsIpv6() throws Exception {
        // Java turns "::ffff:a.b.c.d" text into an IPv4 address by itself, so build the IPv6 form directly
        assertTrue(PrivateAddress.isPrivate(Inet6Address.getByAddress(null, mapped(192, 168, 0, 1), null)));
        assertFalse(PrivateAddress.isPrivate(Inet6Address.getByAddress(null, mapped(8, 8, 8, 8), null)));
    }

    @Test
    void connections() {
        assertTrue(PrivateAddress.isPrivate(new InetSocketAddress("127.0.0.1", 25565)));
        assertFalse(PrivateAddress.isPrivate(new InetSocketAddress("8.8.8.8", 25565)));
        assertFalse(PrivateAddress.isPrivate(InetSocketAddress.createUnresolved("example.invalid", 25565)));
        assertFalse(PrivateAddress.isPrivate((SocketAddress) null));
        // a connection that is not over the network (singleplayer, LAN host) counts as private
        assertTrue(PrivateAddress.isPrivate(new SocketAddress() {}));
    }

    private static byte[] mapped(int a, int b, int c, int d) {
        byte[] bytes = new byte[16];
        bytes[10] = (byte) 0xFF;
        bytes[11] = (byte) 0xFF;
        bytes[12] = (byte) a;
        bytes[13] = (byte) b;
        bytes[14] = (byte) c;
        bytes[15] = (byte) d;
        return bytes;
    }
}
