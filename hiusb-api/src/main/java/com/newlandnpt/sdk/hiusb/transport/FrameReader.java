package com.newlandnpt.sdk.hiusb.transport;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;

import java.util.Arrays;

public final class FrameReader {

    private final int maxFrameLength;
    private byte[] buffer;
    private int size;

    public FrameReader() {
        this(HiUsbFrames.MAX_FRAME_LENGTH);
    }

    public FrameReader(int maxFrameLength) {
        if (maxFrameLength <= 0) {
            throw new IllegalArgumentException("maxFrameLength must be > 0");
        }
        this.maxFrameLength = maxFrameLength;
        this.buffer = new byte[8192];
    }

    public void reset() {
        size = 0;
    }

    public void push(byte[] data, int offset, int length, HiUsbFrameSink sink) {
        if (length <= 0) {
            return;
        }
        append(data, offset, length);
        drain(sink);
    }

    private void append(byte[] data, int offset, int length) {
        int required = size + length;
        if (required > buffer.length) {
            int capacity = buffer.length;
            while (capacity < required) {
                capacity <<= 1;
            }
            if (capacity > HiUsbFrames.HEADER_SIZE + maxFrameLength) {
                capacity = Math.max(required, HiUsbFrames.HEADER_SIZE + maxFrameLength);
            }
            buffer = Arrays.copyOf(buffer, capacity);
        }
        System.arraycopy(data, offset, buffer, size, length);
        size = required;
    }

    private void drain(HiUsbFrameSink sink) {
        int offset = 0;
        while (size - offset >= HiUsbFrames.HEADER_SIZE) {
            int payloadLength = HiUsbFrames.readLength(buffer, offset);
            if (payloadLength <= 0 || payloadLength > maxFrameLength) {
                int invalidLength = payloadLength;
                size = 0;
                throw new TransportException(HiUsbErrorCode.RPC_PROTOCOL_ERROR,
                        "invalid frame length " + invalidLength);
            }
            if (size - offset - HiUsbFrames.HEADER_SIZE < payloadLength) {
                break;
            }
            byte[] payload = Arrays.copyOfRange(buffer, offset + HiUsbFrames.HEADER_SIZE,
                    offset + HiUsbFrames.HEADER_SIZE + payloadLength);
            offset += HiUsbFrames.HEADER_SIZE + payloadLength;
            sink.onFrame(payload);
        }
        if (offset > 0) {
            int remaining = size - offset;
            if (remaining > 0) {
                System.arraycopy(buffer, offset, buffer, 0, remaining);
            }
            size = remaining;
        }
    }
}
