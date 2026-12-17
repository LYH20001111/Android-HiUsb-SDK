package com.newlandnpt.sdk.hiusb.rpc;

public final class Protocol {

    /** 本端支持的最高协议版本 */
    public static final int MAX_SUPPORTED_VERSION = 2;

    /** 本端支持的最低协议版本；与 {@link #MAX_SUPPORTED_VERSION} 组成握手协商区间 */
    public static final int MIN_SUPPORTED_VERSION = 2;

    /** 本端版本区间，握手与错误信息统一复用 */
    public static final ProtocolNegotiator.Range LOCAL_RANGE =
            new ProtocolNegotiator.Range(MIN_SUPPORTED_VERSION, MAX_SUPPORTED_VERSION);

    public static final String SDK_VERSION = "2.3.0";

    public static final String FIELD_TYPE = "type";
    /** 信封级帧版本；握手协商结果由 {@link #FIELD_MIN_VERSION}/{@link #FIELD_MAX_VERSION} 决定 */
    public static final String FIELD_PROTOCOL_VERSION = "protocolVersion";
    public static final String FIELD_MIN_VERSION = "minVersion";
    public static final String FIELD_MAX_VERSION = "maxVersion";
    public static final String FIELD_SESSION_ID = "sessionId";
    public static final String FIELD_REQUEST_ID = "requestId";
    public static final String FIELD_APP_ID = "appId";
    public static final String FIELD_SERVICE_ID = "serviceId";
    public static final String FIELD_METHOD_ID = "methodId";
    public static final String FIELD_PAYLOAD = "payload";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_ERROR_CODE = "errorCode";
    public static final String FIELD_ERROR_MESSAGE = "errorMessage";

    public static final String ROLE = "role";
    public static final String ROLE_HOST = "host";
    public static final String ROLE_DEVICE = "device";

    /** 设备端在握手中声明的心跳周期；缺省表示对端不支持心跳 */
    public static final String FIELD_HEARTBEAT_INTERVAL = "heartbeatInterval";

    public static final String REGISTRY_APPS = "apps";
    public static final String APP_ID = "appId";
    public static final String APP_NAME = "appName";
    public static final String APP_VERSION = "appVersion";
    public static final String API_FINGERPRINT = "apiFingerprint";
    public static final String SERVICES = "services";
    public static final String SERVICE_ID = "serviceId";
    public static final String SERVICE_CLASS = "className";
    public static final String METHODS = "methods";

    private Protocol() {
    }
}
