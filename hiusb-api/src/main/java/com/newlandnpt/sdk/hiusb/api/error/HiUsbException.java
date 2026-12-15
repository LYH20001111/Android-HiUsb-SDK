package com.newlandnpt.sdk.hiusb.api.error;

public final class HiUsbException extends RuntimeException {

    private final int code;

    public HiUsbException(int code) {
        this(code, HiUsbErrorCode.messageOf(code));
    }

    public HiUsbException(int code, String message) {
        super(message);
        this.code = code;
    }

    public HiUsbException(int code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public int code() {
        return code;
    }
}
