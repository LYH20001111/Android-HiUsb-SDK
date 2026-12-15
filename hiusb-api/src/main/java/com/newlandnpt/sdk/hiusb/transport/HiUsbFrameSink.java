package com.newlandnpt.sdk.hiusb.transport;

public interface HiUsbFrameSink {

    void onFrame(byte[] payload);
}
