package com.newlandnpt.sdk.hiusb.api.listener;

public interface HiUsbCallback<T> {

    void onSuccess(T response);

    void onError(int code, String message);
}
