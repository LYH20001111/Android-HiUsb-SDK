package com.newlandnpt.sdk.hiusb.api.log;

public interface HiUsbLogger {

    void d(String tag, String message);

    void i(String tag, String message);

    void w(String tag, String message);

    void e(String tag, String message, Throwable throwable);
}
