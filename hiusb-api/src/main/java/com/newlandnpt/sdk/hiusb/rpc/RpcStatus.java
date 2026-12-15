package com.newlandnpt.sdk.hiusb.rpc;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;

public enum RpcStatus {
    SUCCESS(HiUsbErrorCode.SUCCESS),
    BUSINESS_ERROR(HiUsbErrorCode.BUSINESS_ERROR_BASE),
    INVALID_REQUEST(HiUsbErrorCode.RPC_INVALID_REQUEST),
    APP_NOT_FOUND(HiUsbErrorCode.APP_NOT_FOUND),
    METHOD_NOT_FOUND(HiUsbErrorCode.RPC_METHOD_NOT_FOUND),
    INTERNAL_ERROR(HiUsbErrorCode.RPC_INTERNAL_ERROR),
    BUSY(HiUsbErrorCode.RPC_BUSY);

    private final int defaultErrorCode;

    RpcStatus(int defaultErrorCode) {
        this.defaultErrorCode = defaultErrorCode;
    }

    public int defaultErrorCode() {
        return defaultErrorCode;
    }

    public static RpcStatus fromWireName(String name) {
        if (name == null) {
            return null;
        }
        for (RpcStatus status : values()) {
            if (status.name().equals(name)) {
                return status;
            }
        }
        return null;
    }
}
