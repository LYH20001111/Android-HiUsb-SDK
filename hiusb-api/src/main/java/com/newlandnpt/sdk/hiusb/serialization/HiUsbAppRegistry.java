package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;

import java.util.List;
import java.util.Map;

/**
 * 设备端应用注册表：由声明了 {@code @HiUsbApp} 的模块在编译期生成。
 * <p>
 * 一个 APK 可以注册多个逻辑应用，每个应用拥有独立的 appId 与服务实现。
 */
public interface HiUsbAppRegistry {

    List<HiUsbAppInfo> apps();

    HiUsbServices createService(String appId, String serviceId);

    boolean dispatch(String appId,
                     String serviceId,
                     String methodId,
                     HiUsbServices target,
                     PayloadCodec codec,
                     Map<String, Object> payload,
                     HiUsbCallback<?> callback);
}
