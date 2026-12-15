package com.newlandnpt.sdk.hiusb.transport;

public interface HiUsbTransport {

    interface Listener {

        void onFrame(byte[] payload);

        void onClosed(int code, String message, Throwable cause);
    }

    void start(Listener listener);

    void send(byte[] payload);

    void close();

    boolean isOpen();

    String description();
}
