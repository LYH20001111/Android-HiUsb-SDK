package com.newlandnpt.sdk.hiusb.rpc;

import java.util.LinkedHashMap;
import java.util.Map;

public final class Envelope {

    private MessageType type;
    private int protocolVersion = Protocol.MAX_SUPPORTED_VERSION;
    private String sessionId;
    private String requestId;
    private String appId;
    private String serviceId;
    private String methodId;
    private RpcStatus status;
    private int errorCode;
    private String errorMessage;
    private Map<String, Object> payload;

    public MessageType type() {
        return type;
    }

    public Envelope type(MessageType value) {
        this.type = value;
        return this;
    }

    public int protocolVersion() {
        return protocolVersion;
    }

    public Envelope protocolVersion(int value) {
        this.protocolVersion = value;
        return this;
    }

    public String sessionId() {
        return sessionId;
    }

    public Envelope sessionId(String value) {
        this.sessionId = value;
        return this;
    }

    public String requestId() {
        return requestId;
    }

    public Envelope requestId(String value) {
        this.requestId = value;
        return this;
    }

    public String appId() {
        return appId;
    }

    public Envelope appId(String value) {
        this.appId = value;
        return this;
    }

    public String serviceId() {
        return serviceId;
    }

    public Envelope serviceId(String value) {
        this.serviceId = value;
        return this;
    }

    public String methodId() {
        return methodId;
    }

    public Envelope methodId(String value) {
        this.methodId = value;
        return this;
    }

    public RpcStatus status() {
        return status;
    }

    public Envelope status(RpcStatus value) {
        this.status = value;
        return this;
    }

    public int errorCode() {
        return errorCode;
    }

    public Envelope errorCode(int value) {
        this.errorCode = value;
        return this;
    }

    public String errorMessage() {
        return errorMessage;
    }

    public Envelope errorMessage(String value) {
        this.errorMessage = value;
        return this;
    }

    public Map<String, Object> payload() {
        return payload;
    }

    public Envelope payload(Map<String, Object> value) {
        this.payload = value;
        return this;
    }

    public Envelope payloadOf(Object... keysAndValues) {
        if (keysAndValues.length == 0) {
            this.payload = null;
            return this;
        }
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("keysAndValues must be pairs");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(String.valueOf(keysAndValues[i]), keysAndValues[i + 1]);
        }
        this.payload = map;
        return this;
    }

    @Override
    public String toString() {
        return "Envelope{type=" + type
                + ", sessionId='" + sessionId + '\''
                + ", requestId='" + requestId + '\''
                + ", appId='" + appId + '\''
                + ", serviceId='" + serviceId + '\''
                + ", methodId='" + methodId + '\''
                + ", status=" + status
                + ", errorCode=" + errorCode
                + '}';
    }
}
