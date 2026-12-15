package com.newlandnpt.sdk.hiusb.api.error;

public final class HiUsbErrorCode {

    public static final int SUCCESS = 0;

    public static final int USB_DEVICE_NOT_FOUND = 1001;
    public static final int USB_PERMISSION_DENIED = 1002;
    public static final int USB_OPEN_FAILED = 1003;
    public static final int USB_TRANSFER_FAILED = 1004;
    public static final int USB_DISCONNECTED = 1005;
    public static final int USB_ACCESSORY_UNAVAILABLE = 1006;
    public static final int USB_IO_ERROR = 1007;
    public static final int USB_DEVICE_AMBIGUOUS = 1008;

    public static final int SESSION_NOT_ESTABLISHED = 2001;
    public static final int SESSION_CLOSED = 2002;
    public static final int HANDSHAKE_TIMEOUT = 2003;
    public static final int PROTOCOL_VERSION_MISMATCH = 2004;
    public static final int HANDSHAKE_FAILED = 2005;
    public static final int SESSION_BUSY = 2006;
    public static final int SESSION_INVALID_STATE = 2007;

    public static final int RPC_TIMEOUT = 3001;
    public static final int RPC_BUSY = 3002;
    public static final int RPC_INVALID_REQUEST = 3003;
    public static final int RPC_INTERNAL_ERROR = 3004;
    public static final int RPC_METHOD_NOT_FOUND = 3005;
    public static final int RPC_SEND_FAILED = 3006;
    public static final int RPC_PROTOCOL_ERROR = 3007;

    public static final int APP_NOT_FOUND = 4001;
    public static final int SERVICE_NOT_FOUND = 4002;
    public static final int API_FINGERPRINT_MISMATCH = 4003;
    public static final int SERVICE_UNAVAILABLE = 4004;
    public static final int SERVICE_CREATE_FAILED = 4005;

    public static final int SERIALIZATION_FAILED = 5001;
    public static final int DESERIALIZATION_FAILED = 5002;

    public static final int AUTH_FAILED = 6001;

    public static final int RUNTIME_NOT_INITIALIZED = 7001;
    public static final int RUNTIME_INIT_FAILED = 7002;
    public static final int RUNTIME_INTERNAL_ERROR = 7003;

    public static final int BUSINESS_ERROR_BASE = 8000;

    private HiUsbErrorCode() {
    }

    public static String messageOf(int code) {
        switch (code) {
            case SUCCESS:
                return "SUCCESS";
            case USB_DEVICE_NOT_FOUND:
                return "USB_DEVICE_NOT_FOUND";
            case USB_PERMISSION_DENIED:
                return "USB_PERMISSION_DENIED";
            case USB_OPEN_FAILED:
                return "USB_OPEN_FAILED";
            case USB_TRANSFER_FAILED:
                return "USB_TRANSFER_FAILED";
            case USB_DISCONNECTED:
                return "USB_DISCONNECTED";
            case USB_ACCESSORY_UNAVAILABLE:
                return "USB_ACCESSORY_UNAVAILABLE";
            case USB_IO_ERROR:
                return "USB_IO_ERROR";
            case USB_DEVICE_AMBIGUOUS:
                return "USB_DEVICE_AMBIGUOUS";
            case SESSION_NOT_ESTABLISHED:
                return "SESSION_NOT_ESTABLISHED";
            case SESSION_CLOSED:
                return "SESSION_CLOSED";
            case HANDSHAKE_TIMEOUT:
                return "HANDSHAKE_TIMEOUT";
            case PROTOCOL_VERSION_MISMATCH:
                return "PROTOCOL_VERSION_MISMATCH";
            case HANDSHAKE_FAILED:
                return "HANDSHAKE_FAILED";
            case SESSION_BUSY:
                return "SESSION_BUSY";
            case SESSION_INVALID_STATE:
                return "SESSION_INVALID_STATE";
            case RPC_TIMEOUT:
                return "RPC_TIMEOUT";
            case RPC_BUSY:
                return "RPC_BUSY";
            case RPC_INVALID_REQUEST:
                return "RPC_INVALID_REQUEST";
            case RPC_INTERNAL_ERROR:
                return "RPC_INTERNAL_ERROR";
            case RPC_METHOD_NOT_FOUND:
                return "RPC_METHOD_NOT_FOUND";
            case RPC_SEND_FAILED:
                return "RPC_SEND_FAILED";
            case RPC_PROTOCOL_ERROR:
                return "RPC_PROTOCOL_ERROR";
            case APP_NOT_FOUND:
                return "APP_NOT_FOUND";
            case SERVICE_NOT_FOUND:
                return "SERVICE_NOT_FOUND";
            case API_FINGERPRINT_MISMATCH:
                return "API_FINGERPRINT_MISMATCH";
            case SERVICE_UNAVAILABLE:
                return "SERVICE_UNAVAILABLE";
            case SERVICE_CREATE_FAILED:
                return "SERVICE_CREATE_FAILED";
            case SERIALIZATION_FAILED:
                return "SERIALIZATION_FAILED";
            case DESERIALIZATION_FAILED:
                return "DESERIALIZATION_FAILED";
            case AUTH_FAILED:
                return "AUTH_FAILED";
            case RUNTIME_NOT_INITIALIZED:
                return "RUNTIME_NOT_INITIALIZED";
            case RUNTIME_INIT_FAILED:
                return "RUNTIME_INIT_FAILED";
            case RUNTIME_INTERNAL_ERROR:
                return "RUNTIME_INTERNAL_ERROR";
            default:
                return "UNKNOWN_ERROR";
        }
    }
}
