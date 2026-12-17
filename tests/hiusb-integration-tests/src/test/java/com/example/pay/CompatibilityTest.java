package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.device.HiUsbDeviceRuntime;
import com.newlandnpt.sdk.hiusb.rpc.Envelope;
import com.newlandnpt.sdk.hiusb.rpc.EnvelopeCodec;
import com.newlandnpt.sdk.hiusb.rpc.MessageType;
import com.newlandnpt.sdk.hiusb.rpc.Protocol;
import com.newlandnpt.sdk.hiusb.rpc.RpcStatus;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModules;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;
import com.newlandnpt.sdk.hiusb.transport.fixture.MemoryTransport;

import org.junit.After;
import org.junit.Test;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 验证 DEVICE 侧对「版本区间」的处理：区间有交集即建会话、无交集明确拒绝、
 * 缺少区间视为握手失败、更高版本才有的消息类型不影响既有会话。
 */
public class CompatibilityTest {

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private final EnvelopeCodec codec = new EnvelopeCodec();
    private final List<Envelope> received = new ArrayList<>();

    private HiUsbDeviceRuntime device;
    private MemoryTransport hostSide;

    @After
    public void tearDown() {
        if (device != null) {
            device.stop();
        }
        if (hostSide != null) {
            hostSide.close();
        }
    }

    @Test
    public void establishesSessionWithPeerThatDeclaresRange() throws Exception {
        startDevice();
        hostSide.send(codec.encode(handshake(Protocol.MIN_SUPPORTED_VERSION, Protocol.MAX_SUPPORTED_VERSION)));

        Envelope reply = await(MessageType.HANDSHAKE, 2000L);

        assertNotNull(reply);
        assertEquals(Protocol.MAX_SUPPORTED_VERSION, reply.protocolVersion());
        assertEquals(Protocol.MIN_SUPPORTED_VERSION, intField(reply, Protocol.FIELD_MIN_VERSION));
        assertEquals(Protocol.MAX_SUPPORTED_VERSION, intField(reply, Protocol.FIELD_MAX_VERSION));
        assertEquals("range-session", device.activeSessionId());
    }

    @Test
    public void rejectsPeerWithoutVersionRange() throws Exception {
        startDevice();
        hostSide.send(codec.encode(new Envelope()
                .type(MessageType.HANDSHAKE)
                .protocolVersion(Protocol.MAX_SUPPORTED_VERSION)
                .sessionId("no-range-session")
                .requestId("r-no-range")));

        Envelope reply = await(MessageType.RESPONSE, 2000L);

        assertNotNull(reply);
        assertEquals(RpcStatus.INVALID_REQUEST, reply.status());
        assertEquals(HiUsbErrorCode.HANDSHAKE_FAILED, reply.errorCode());
        assertNull(device.activeSessionId());
    }

    @Test
    public void rejectsPeerWithoutCommonVersion() throws Exception {
        startDevice();
        hostSide.send(codec.encode(handshake(Protocol.MIN_SUPPORTED_VERSION - 1,
                Protocol.MIN_SUPPORTED_VERSION - 1)));

        Envelope reply = await(MessageType.RESPONSE, 2000L);

        assertNotNull(reply);
        assertEquals(RpcStatus.INVALID_REQUEST, reply.status());
        assertEquals(HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH, reply.errorCode());
        assertNull(device.activeSessionId());
    }

    @Test
    public void ignoresUnknownMessageTypeWithoutClosingSession() throws Exception {
        startDevice();
        hostSide.send(codec.encode(handshake(Protocol.MIN_SUPPORTED_VERSION, Protocol.MAX_SUPPORTED_VERSION)));
        assertNotNull(await(MessageType.HANDSHAKE, 2000L));

        hostSide.send("{\"type\":\"FUTURE_FEATURE\",\"protocolVersion\":2,\"sessionId\":\"range-session\"}"
                .getBytes(UTF_8));
        sleep(200L);

        assertTrue("unknown message type must not close the session", hostSide.isOpen());
        assertEquals("range-session", device.activeSessionId());
    }

    private void startDevice() {
        device = HiUsbDeviceRuntime.create(HiUsbModules.contract(), HiUsbModules.appRegistry(),
                HiUsbConfig.defaults());
        device.start();
        MemoryTransport[] pair = MemoryTransport.pair();
        hostSide = pair[0];
        device.attach(pair[1]);
        hostSide.start(new HiUsbTransport.Listener() {
            @Override
            public void onFrame(byte[] payload) {
                synchronized (received) {
                    received.add(codec.decode(payload));
                    received.notifyAll();
                }
            }

            @Override
            public void onClosed(int code, String message, Throwable cause) {
            }
        });
    }

    private static Envelope handshake(int min, int max) {
        return new Envelope()
                .type(MessageType.HANDSHAKE)
                .protocolVersion(max)
                .sessionId("range-session")
                .requestId("r-range")
                .payloadOf(Protocol.ROLE, Protocol.ROLE_HOST,
                        Protocol.FIELD_MIN_VERSION, min,
                        Protocol.FIELD_MAX_VERSION, max);
    }

    private static int intField(Envelope envelope, String name) {
        Object value = envelope.payload() == null ? null : envelope.payload().get(name);
        return value instanceof Number ? ((Number) value).intValue() : -1;
    }

    private Envelope await(MessageType type, long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        synchronized (received) {
            while (true) {
                for (Envelope envelope : received) {
                    if (envelope.type() == type) {
                        received.remove(envelope);
                        return envelope;
                    }
                }
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0L) {
                    return null;
                }
                received.wait(remaining);
            }
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
