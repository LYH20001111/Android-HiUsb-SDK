package com.newlandnpt.sdk.hiusb.host;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;

public interface HiUsbTransportProvider {

    HiUsbTransport open() throws HiUsbException;

    void release();
}
