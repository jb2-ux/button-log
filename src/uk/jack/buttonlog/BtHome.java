package uk.jack.buttonlog;

/** Minimal BTHome v2 parser (unencrypted). Service data UUID 0xFCD2. */
final class BtHome {
    static final class Packet {
        boolean encrypted;
        int version;
        int packetId = -1;
        int battery = -1;
        int button = -1;
    }

    private BtHome() {}

    static Packet parse(byte[] d) {
        if (d == null || d.length < 1) return null;
        Packet p = new Packet();
        int info = d[0] & 0xFF;
        p.encrypted = (info & 0x01) != 0;
        p.version = (info >> 5) & 0x07;
        if (p.encrypted || p.version != 2) return p;
        int i = 1;
        while (i < d.length) {
            int id = d[i] & 0xFF;
            i++;
            int len;
            if (id == 0x53 || id == 0x54) {
                if (i >= d.length) break;
                len = d[i] & 0xFF;
                i++;
            } else {
                len = size(id);
            }
            if (len < 0 || i + len > d.length) break;
            switch (id) {
                case 0x00: p.packetId = d[i] & 0xFF; break;
                case 0x01: p.battery = d[i] & 0xFF; break;
                case 0x3A: {
                    int v = d[i] & 0xFF;
                    if (p.button <= 0) p.button = v;
                    break;
                }
                default: break;
            }
            i += len;
        }
        return p;
    }

    /** Object data length in bytes per BTHome v2 spec, or -1 if unknown. */
    private static int size(int id) {
        if (id >= 0x0F && id <= 0x2F) {
            // binary sensors are 1 byte, except a few numeric ones in this range
            switch (id) {
                case 0x12: case 0x13: case 0x14: return 2;
                default: return 1;
            }
        }
        switch (id) {
            case 0x00: case 0x01: case 0x09: case 0x3A: case 0x46:
            case 0x57: case 0x58: case 0x59: case 0x60: return 1;
            case 0x02: case 0x03: case 0x06: case 0x07: case 0x08: case 0x0C:
            case 0x0D: case 0x0E: case 0x3C: case 0x3D: case 0x3F: case 0x40:
            case 0x41: case 0x43: case 0x44: case 0x45: case 0x47: case 0x48:
            case 0x49: case 0x4A: case 0x51: case 0x52: case 0x56: case 0x5A:
            case 0x5D: case 0x5E: case 0x5F: case 0x61: case 0xF0: return 2;
            case 0x04: case 0x05: case 0x0A: case 0x0B: case 0x42: case 0x4B:
            case 0xF2: return 3;
            case 0x3E: case 0x4C: case 0x4D: case 0x4E: case 0x4F: case 0x50:
            case 0x55: case 0x5B: case 0x5C: case 0xF1: return 4;
            default: return -1;
        }
    }

    static String eventName(int v) {
        switch (v) {
            case 0x01: return "single";
            case 0x02: return "double";
            case 0x03: return "triple";
            case 0x04: return "long";
            case 0x05: return "long double";
            case 0x06: return "long triple";
            case 0x80: return "hold";
            default: return "event 0x" + Integer.toHexString(v);
        }
    }
}
