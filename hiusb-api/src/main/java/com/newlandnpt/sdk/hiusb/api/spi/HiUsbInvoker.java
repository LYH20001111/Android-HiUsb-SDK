package com.newlandnpt.sdk.hiusb.api.spi;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;

public interface HiUsbInvoker {

    void invoke(String appId,
                String serviceId,
                String methodId,
                HiUsbRequest request,
                Class<? extends HiUsbResponse> responseType,
                HiUsbCallback<?> callback);
}
