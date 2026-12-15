package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;

import com.squareup.moshi.Moshi;

import java.util.List;
import java.util.Map;

public interface HiUsbModule {

    String appId();

    String appName();

    String appVersion();

    String appFingerprint();

    List<HiUsbServiceInfo> services();

    boolean supportsProxy(Class<? extends HiUsbServices> serviceType);

    <T extends HiUsbServices> T createProxy(Class<T> serviceType, HiUsbInvoker invoker);

    HiUsbServices createService(String serviceId);

    boolean dispatch(String serviceId, String methodId, HiUsbServices target,
                     PayloadCodec codec, Map<String, Object> payload, HiUsbCallback<?> callback);

    void registerAdapters(Moshi.Builder builder);
}
