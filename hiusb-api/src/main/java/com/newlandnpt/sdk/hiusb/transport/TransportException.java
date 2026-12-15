package com.newlandnpt.sdk.hiusb.transport;

public class TransportException extends RuntimeException {

    private final int code;

    public TransportException(int code, String message) {
        super(message);
        this.code = code;
    }

    public TransportException(int code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public int code() {
        return code;
    }
}
