package com.newlandnpt.sdk.hiusb.rpc;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class EnvelopeCodecTest {

    private final EnvelopeCodec codec = new EnvelopeCodec();

    @Test
    public void roundTripsRequest() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", "ORDER-1");
        payload.put("amount", 100L);

        Envelope original = new Envelope()
                .type(MessageType.REQUEST)
                .protocolVersion(Protocol.MAX_SUPPORTED_VERSION)
                .sessionId("session-1")
                .requestId("request-1")
                .appId("HiUsb")
                .serviceId("com.example.HiUsbPaymentService")
                .methodId("cardPayment")
                .payload(payload);

        Envelope decoded = codec.decode(codec.encode(original));

        assertEquals(MessageType.REQUEST, decoded.type());
        assertEquals(Protocol.MAX_SUPPORTED_VERSION, decoded.protocolVersion());
        assertEquals("session-1", decoded.sessionId());
        assertEquals("request-1", decoded.requestId());
        assertEquals("HiUsb", decoded.appId());
        assertEquals("com.example.HiUsbPaymentService", decoded.serviceId());
        assertEquals("cardPayment", decoded.methodId());
        assertEquals("ORDER-1", decoded.payload().get("orderId"));
        assertEquals(100L, decoded.payload().get("amount"));
    }

    @Test
    public void keepsIntegralNumbersIntegral() {
        Envelope envelope = new Envelope()
                .type(MessageType.HANDSHAKE)
                .payloadOf("protocolVersion", 1);
        String json = codec.encodeToString(envelope);
        assertTrue(json, json.contains("\"protocolVersion\": 1"));
        assertFalse(json, json.contains("1.0"));
    }

    @Test
    public void roundTripsResponseWithError() {
        Envelope original = new Envelope()
                .type(MessageType.RESPONSE)
                .requestId("request-2")
                .status(RpcStatus.BUSINESS_ERROR)
                .errorCode(8001)
                .errorMessage("payment declined");
        Envelope decoded = codec.decode(codec.encode(original));

        assertEquals(MessageType.RESPONSE, decoded.type());
        assertEquals(RpcStatus.BUSINESS_ERROR, decoded.status());
        assertEquals(8001, decoded.errorCode());
        assertEquals("payment declined", decoded.errorMessage());
        assertNull(decoded.payload());
    }

    @Test
    public void defaultsErrorCodeFromStatus() {
        Envelope decoded = codec.decode("{\"type\":\"RESPONSE\",\"requestId\":\"r\",\"status\":\"INTERNAL_ERROR\"}");
        assertEquals(RpcStatus.INTERNAL_ERROR.defaultErrorCode(), decoded.errorCode());
    }

    @Test
    public void ignoresUnknownFields() {
        String json = "{\"type\":\"RESPONSE\",\"requestId\":\"r1\",\"status\":\"SUCCESS\","
                + "\"futureField\":{\"a\":1},\"payload\":null}";
        Envelope decoded = codec.decode(json);
        assertEquals(MessageType.RESPONSE, decoded.type());
        assertEquals(RpcStatus.SUCCESS, decoded.status());
        assertNull(decoded.payload());
    }

    @Test
    public void parsesNestedRegistryPayload() {
        Map<String, Object> service = new LinkedHashMap<>();
        service.put("serviceId", "svc");
        service.put("methods", new ArrayList<Object>(Arrays.asList("a", "b")));
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("appId", "HiUsb");
        app.put("services", new ArrayList<Object>(Arrays.asList(service)));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("apps", new ArrayList<Object>(Arrays.asList(app)));

        Envelope decoded = codec.decode(codec.encode(new Envelope()
                .type(MessageType.APP_REGISTRY)
                .payload(payload)));

        List<Object> apps = JsonTrees.asList(decoded.payload().get("apps"));
        assertEquals(1, apps.size());
        Map<String, Object> decodedApp = JsonTrees.asMap(apps.get(0));
        assertEquals("HiUsb", JsonTrees.asString(decodedApp.get("appId")));
        List<Object> services = JsonTrees.asList(decodedApp.get("services"));
        assertEquals(1, services.size());
        List<Object> methods = JsonTrees.asList(JsonTrees.asMap(services.get(0)).get("methods"));
        assertEquals(Arrays.asList("a", "b"), methods);
    }

    @Test
    public void toleratesUnknownMessageType() {
        // 新版本对端发来的扩展消息类型不能拖垮旧会话
        Envelope decoded = codec.decode("{\"type\":\"FUTURE_FEATURE\",\"protocolVersion\":2}");
        assertEquals(MessageType.UNKNOWN, decoded.type());
    }

    @Test
    public void toleratesMissingMessageType() {
        Envelope decoded = codec.decode("{\"protocolVersion\":2}");
        assertEquals(MessageType.UNKNOWN, decoded.type());
    }

    @Test
    public void roundTripsVersionRange() {
        Envelope original = new Envelope()
                .type(MessageType.HANDSHAKE)
                .sessionId("s-1")
                .payloadOf(Protocol.FIELD_MIN_VERSION, Protocol.MIN_SUPPORTED_VERSION,
                        Protocol.FIELD_MAX_VERSION, Protocol.MAX_SUPPORTED_VERSION);

        Envelope decoded = codec.decode(codec.encode(original));

        assertEquals(Protocol.MIN_SUPPORTED_VERSION,
                ((Number) decoded.payload().get(Protocol.FIELD_MIN_VERSION)).intValue());
        assertEquals(Protocol.MAX_SUPPORTED_VERSION,
                ((Number) decoded.payload().get(Protocol.FIELD_MAX_VERSION)).intValue());
    }
    @Test
    public void rejectsMalformedJson() {
        try {
            codec.decode("{\"type\":");
            fail("expected RpcProtocolException");
        } catch (RpcProtocolException expected) {
            assertTrue(expected.getMessage().contains("decode"));
        }
    }
}
