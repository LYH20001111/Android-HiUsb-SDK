package com.newlandnpt.sdk.hiusb.rpc;

public enum MessageType {
    HANDSHAKE,
    APP_REGISTRY,
    REQUEST,
    RESPONSE,
    EVENT,
    HEARTBEAT;

    public static MessageType fromWireName(String name) {
        if (name == null) {
            return null;
        }
        for (MessageType type : values()) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        return null;
    }
}
