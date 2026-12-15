package com.newlandnpt.sdk.hiusb.transport;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class FrameReaderTest {

    private static byte[] payload(int length, int seed) {
        byte[] data = new byte[length];
        new Random(seed).nextBytes(data);
        return data;
    }

    private static final class CollectingSink implements HiUsbFrameSink {
        final List<byte[]> frames = new ArrayList<>();

        @Override
        public void onFrame(byte[] payload) {
            frames.add(payload);
        }
    }

    @Test
    public void readsFullFrameInSinglePush() {
        byte[] payload = payload(128, 1);
        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();
        reader.push(HiUsbFrames.encode(payload), 0, HiUsbFrames.HEADER_SIZE + payload.length, sink);
        assertEquals(1, sink.frames.size());
        assertArrayEquals(payload, sink.frames.get(0));
    }

    @Test
    public void readsHalfHeader() {
        byte[] payload = payload(32, 2);
        byte[] frame = HiUsbFrames.encode(payload);
        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();

        reader.push(frame, 0, 2, sink);
        assertEquals(0, sink.frames.size());
        reader.push(frame, 2, frame.length - 2, sink);
        assertEquals(1, sink.frames.size());
        assertArrayEquals(payload, sink.frames.get(0));
    }

    @Test
    public void readsHalfPayload() {
        byte[] payload = payload(64, 3);
        byte[] frame = HiUsbFrames.encode(payload);
        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();

        reader.push(frame, 0, HiUsbFrames.HEADER_SIZE + 10, sink);
        assertEquals(0, sink.frames.size());
        reader.push(frame, HiUsbFrames.HEADER_SIZE + 10, frame.length - HiUsbFrames.HEADER_SIZE - 10, sink);
        assertEquals(1, sink.frames.size());
        assertArrayEquals(payload, sink.frames.get(0));
    }

    @Test
    public void readsByteByByte() {
        byte[] payload = payload(37, 4);
        byte[] frame = HiUsbFrames.encode(payload);
        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();
        for (byte b : frame) {
            reader.push(new byte[]{b}, 0, 1, sink);
        }
        assertEquals(1, sink.frames.size());
        assertArrayEquals(payload, sink.frames.get(0));
    }

    @Test
    public void readsStickyFrames() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<byte[]> expected = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            byte[] payload = payload(100 + i, 10 + i);
            expected.add(payload);
            byte[] frame = HiUsbFrames.encode(payload);
            out.write(frame, 0, frame.length);
        }
        byte[] all = out.toByteArray();

        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();
        reader.push(all, 0, all.length, sink);

        assertEquals(expected.size(), sink.frames.size());
        for (int i = 0; i < expected.size(); i++) {
            assertArrayEquals(expected.get(i), sink.frames.get(i));
        }
    }

    @Test
    public void readsTailAndHeadInOnePush() {
        byte[] first = payload(50, 20);
        byte[] second = payload(60, 21);
        byte[] firstFrame = HiUsbFrames.encode(first);
        byte[] secondFrame = HiUsbFrames.encode(second);

        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();

        reader.push(firstFrame, 0, 30, sink);
        byte[] combined = new byte[(firstFrame.length - 30) + 20];
        System.arraycopy(firstFrame, 30, combined, 0, firstFrame.length - 30);
        System.arraycopy(secondFrame, 0, combined, firstFrame.length - 30, 20);
        reader.push(combined, 0, combined.length, sink);
        assertEquals(1, sink.frames.size());

        reader.push(secondFrame, 20, secondFrame.length - 20, sink);
        assertEquals(2, sink.frames.size());
        assertArrayEquals(second, sink.frames.get(1));
    }

    @Test
    public void acceptsMaximumFrame() {
        byte[] payload = payload(HiUsbFrames.MAX_FRAME_LENGTH, 30);
        byte[] frame = HiUsbFrames.encode(payload);
        FrameReader reader = new FrameReader();
        CollectingSink sink = new CollectingSink();
        int offset = 0;
        int chunk = 64 * 1024;
        while (offset < frame.length) {
            int length = Math.min(chunk, frame.length - offset);
            reader.push(frame, offset, length, sink);
            offset += length;
        }
        assertEquals(1, sink.frames.size());
        assertArrayEquals(payload, sink.frames.get(0));
    }

    @Test
    public void rejectsOversizedLength() {
        byte[] header = new byte[HiUsbFrames.HEADER_SIZE];
        HiUsbFrames.writeLength(header, 0, HiUsbFrames.MAX_FRAME_LENGTH + 1);
        FrameReader reader = new FrameReader();
        try {
            reader.push(header, 0, header.length, new CollectingSink());
            fail("expected TransportException");
        } catch (TransportException expected) {
            assertEquals(HiUsbErrorCode.RPC_PROTOCOL_ERROR, expected.code());
        }
    }

    @Test
    public void rejectsZeroLength() {
        byte[] header = new byte[HiUsbFrames.HEADER_SIZE];
        FrameReader reader = new FrameReader();
        try {
            reader.push(header, 0, header.length, new CollectingSink());
            fail("expected TransportException");
        } catch (TransportException expected) {
            assertEquals(HiUsbErrorCode.RPC_PROTOCOL_ERROR, expected.code());
        }
    }

    @Test
    public void rejectsNegativeLength() {
        byte[] header = new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
        FrameReader reader = new FrameReader();
        try {
            reader.push(header, 0, header.length, new CollectingSink());
            fail("expected TransportException");
        } catch (TransportException expected) {
            assertEquals(HiUsbErrorCode.RPC_PROTOCOL_ERROR, expected.code());
        }
    }

    @Test
    public void handlesTenThousandFrames() {
        FrameReader reader = new FrameReader();
        final int[] count = new int[1];
        FrameReader finalReader = reader;
        for (int i = 0; i < 10_000; i++) {
            byte[] payload = payload(16, i);
            byte[] frame = HiUsbFrames.encode(payload);
            finalReader.push(frame, 0, frame.length, new HiUsbFrameSink() {
                @Override
                public void onFrame(byte[] data) {
                    count[0]++;
                }
            });
        }
        assertEquals(10_000, count[0]);
    }

    @Test
    public void encodesBigEndianLength() {
        byte[] payload = payload(0x01020304 % 1000, 40);
        byte[] frame = HiUsbFrames.encode(payload);
        int length = HiUsbFrames.readLength(frame, 0);
        assertEquals(payload.length, length);
        assertEquals((byte) ((payload.length >>> 24) & 0xFF), frame[0]);
        assertEquals((byte) ((payload.length >>> 16) & 0xFF), frame[1]);
        assertEquals((byte) ((payload.length >>> 8) & 0xFF), frame[2]);
        assertEquals((byte) (payload.length & 0xFF), frame[3]);
    }
}
