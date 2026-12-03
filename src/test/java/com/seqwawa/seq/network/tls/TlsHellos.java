package com.seqwawa.seq.network.tls;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** The hellos that open a TLS handshake, read off the wire, where they are still plaintext. */
public final class TlsHellos {

    /** X25519MLKEM768's code point. */
    public static final int X25519_MLKEM768 = 0x11EC;
    /** A client's X25519MLKEM768 share: an ML-KEM-768 encapsulation key, then an X25519 key. */
    public static final int X25519_MLKEM768_CLIENT_SHARE = 1184 + 32;

    private static final int HANDSHAKE_RECORD = 22;
    private static final int CLIENT_HELLO = 1;
    private static final int SERVER_HELLO = 2;
    private static final int SUPPORTED_GROUPS = 10;
    private static final int KEY_SHARE = 51;
    /** The random of a ServerHello that is a HelloRetryRequest (RFC 8446 section 4.1.3). */
    private static final byte[] RETRY_RANDOM =
            HexFormat.of().parseHex("cf21ad74e59a6111be1d8c021e65b891c2a211167abb8c5e079e09e2c8a8339c");

    private TlsHellos() {}

    public record KeyShare(int group, int length) {}

    /** The groups a client offers, in its order, and the key shares it sends with them. */
    public record ClientHello(List<Integer> groups, List<KeyShare> keyShares) {}

    /** The group the server chose, and whether it first asked the client for another share. */
    public record ServerHello(int group, boolean retried) {}

    public static ClientHello clientHello(InputStream wire) throws IOException {
        ByteBuffer hello = ByteBuffer.wrap(new Handshakes(wire).next(CLIENT_HELLO));
        hello.position(2 + 32);
        skip(hello, u8(hello));
        skip(hello, u16(hello));
        skip(hello, u8(hello));
        List<Integer> groups = List.of();
        List<KeyShare> shares = List.of();
        ByteBuffer extensions = slice(hello, u16(hello));
        while (extensions.hasRemaining()) {
            int type = u16(extensions);
            ByteBuffer body = slice(extensions, u16(extensions));
            if (type == SUPPORTED_GROUPS) {
                groups = new ArrayList<>();
                for (ByteBuffer list = slice(body, u16(body)); list.hasRemaining(); ) {
                    groups.add(u16(list));
                }
            } else if (type == KEY_SHARE) {
                shares = new ArrayList<>();
                for (ByteBuffer list = slice(body, u16(body)); list.hasRemaining(); ) {
                    int group = u16(list);
                    int length = u16(list);
                    skip(list, length);
                    shares.add(new KeyShare(group, length));
                }
            }
        }
        return new ClientHello(groups, shares);
    }

    /** The server's choice, past a HelloRetryRequest if it sent one. */
    public static ServerHello serverHello(InputStream wire) throws IOException {
        Handshakes handshakes = new Handshakes(wire);
        boolean retried = false;
        while (true) {
            ByteBuffer hello = ByteBuffer.wrap(handshakes.next(SERVER_HELLO));
            hello.position(2);
            byte[] random = new byte[32];
            hello.get(random);
            skip(hello, u8(hello));
            skip(hello, 2 + 1);
            int group = -1;
            ByteBuffer extensions = slice(hello, u16(hello));
            while (extensions.hasRemaining()) {
                int type = u16(extensions);
                ByteBuffer body = slice(extensions, u16(extensions));
                if (type == KEY_SHARE) {
                    group = u16(body);
                }
            }
            if (!Arrays.equals(random, RETRY_RANDOM)) {
                return new ServerHello(group, retried);
            }
            retried = true;
        }
    }

    public static String name(int group) {
        return switch (group) {
            case X25519_MLKEM768 -> "X25519MLKEM768";
            case 0x001D -> "x25519";
            case 0x0017 -> "secp256r1";
            case 0x0018 -> "secp384r1";
            default -> String.format("0x%04x", group);
        };
    }

    /** Handshake messages from the plaintext handshake records of a stream, skipping other records. */
    private static final class Handshakes {
        private final DataInputStream wire;
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

        Handshakes(InputStream wire) {
            this.wire = new DataInputStream(wire);
        }

        /** The body of the next handshake message of {@code type}, skipping messages of other types. */
        byte[] next(int type) throws IOException {
            while (true) {
                byte[] bytes = pending.toByteArray();
                if (bytes.length >= 4) {
                    int length = (bytes[1] & 0xFF) << 16 | (bytes[2] & 0xFF) << 8 | bytes[3] & 0xFF;
                    if (bytes.length >= 4 + length) {
                        pending.reset();
                        pending.write(bytes, 4 + length, bytes.length - 4 - length);
                        if ((bytes[0] & 0xFF) == type) {
                            return Arrays.copyOfRange(bytes, 4, 4 + length);
                        }
                        continue;
                    }
                }
                int recordType = wire.readUnsignedByte();
                wire.readUnsignedShort();
                byte[] record = new byte[wire.readUnsignedShort()];
                wire.readFully(record);
                if (recordType == HANDSHAKE_RECORD) {
                    pending.write(record);
                } else if (recordType != 20) {
                    // Past the change_cipher_spec a TLS 1.3 peer sends for compatibility, all is encrypted.
                    throw new EOFException("No plaintext handshake message of type " + type + " (record type " + recordType + ")");
                }
            }
        }
    }

    private static int u8(ByteBuffer buffer) {
        return buffer.get() & 0xFF;
    }

    private static int u16(ByteBuffer buffer) {
        return buffer.getShort() & 0xFFFF;
    }

    private static void skip(ByteBuffer buffer, int length) {
        buffer.position(buffer.position() + length);
    }

    private static ByteBuffer slice(ByteBuffer buffer, int length) {
        ByteBuffer slice = buffer.slice(buffer.position(), length);
        skip(buffer, length);
        return slice;
    }
}
