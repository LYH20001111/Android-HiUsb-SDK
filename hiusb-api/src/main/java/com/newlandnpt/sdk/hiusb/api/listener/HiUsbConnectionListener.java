package com.newlandnpt.sdk.hiusb.api.listener;

public interface HiUsbConnectionListener {

    void onConnected(String sessionId);

    void onDisconnected(int code, String message);

    void onError(int code, String message);
}
