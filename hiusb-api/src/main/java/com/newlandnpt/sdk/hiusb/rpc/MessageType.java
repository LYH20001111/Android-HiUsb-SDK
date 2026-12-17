package com.newlandnpt.sdk.hiusb.rpc;

public enum MessageType {
    HANDSHAKE,
    APP_REGISTRY,
    REQUEST,
    RESPONSE,
    EVENT,
    HEARTBEAT,
    /**
     * 无法识别的消息类型（缺失或来自更高版本的对端）。
     * <p>
     * 旧版本对端收到新版本才有的消息类型时不能断开连接，否则任何一次协议扩展都会毁掉整条会话；
     * 统一解析为 UNKNOWN 后由各端丢弃并告警即可。
     */
    UNKNOWN;

    public static MessageType fromWireName(String name) {
        if (name != null) {
            for (MessageType type : values()) {
                if (type != UNKNOWN && type.name().equals(name)) {
                    return type;
                }
            }
        }
        return UNKNOWN;
    }
}
