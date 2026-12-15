package com.newlandnpt.sdk.hiusb.rpc;

public class RpcProtocolException extends RuntimeException {

    public RpcProtocolException(String message) {
        super(message);
    }

    public RpcProtocolException(String message, Throwable cause) {
        super(message, cause);
    }
}
