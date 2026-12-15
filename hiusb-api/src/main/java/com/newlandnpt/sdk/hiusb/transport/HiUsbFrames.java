package com.newlandnpt.sdk.hiusb.transport;

public final class HiUsbFrames {

    public static final int HEADER_SIZE = 4;

    public static final int MAX_FRAME_LENGTH = 1024 * 1024;

    private HiUsbFrames() {
    }

    public static byte[] encode(byte[] payload) {
        if (payload == null) {
            throw new IllegalArgumentException("payload == null");
        }
        if (payload.length > MAX_FRAME_LENGTH) {
            throw new IllegalArgumentException("payload length " + payload.length + " exceeds " + MAX_FRAME_LENGTH);
        }
        byte[] frame = new byte[HEADER_SIZE + payload.length];
        writeLength(frame, 0, payload.length);
        System.arraycopy(payload, 0, frame, HEADER_SIZE, payload.length);
        return frame;
    }

    public static void writeLength(byte[] target, int offset, int length) {
        target[offset] = (byte) ((length >>> 24) & 0xFF);
        target[offset + 1] = (byte) ((length >>> 16) & 0xFF);
        target[offset + 2] = (byte) ((length >>> 8) & 0xFF);
        target[offset + 3] = (byte) (length & 0xFF);
    }

    public static int readLength(byte[] source, int offset) {
        return ((source[offset] & 0xFF) << 24)
                | ((source[offset + 1] & 0xFF) << 16)
                | ((source[offset + 2] & 0xFF) << 8)
                | (source[offset + 3] & 0xFF);
    }
}
