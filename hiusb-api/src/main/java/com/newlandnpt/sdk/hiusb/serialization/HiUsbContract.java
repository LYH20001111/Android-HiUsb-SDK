package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;

import java.util.List;

/**
 * 业务 API 契约：由声明了 {@code @HiUsbMethod} 的模块在编译期生成。
 * <p>
 * 契约与具体应用（appId）无关，Host 端只依赖契约即可调用任意对端应用。
 */
public interface HiUsbContract extends HiUsbAdapterProvider {

    List<HiUsbServiceInfo> services();

    boolean supportsProxy(Class<? extends HiUsbServices> serviceType);

    <T extends HiUsbServices> T createProxy(Class<T> serviceType, HiUsbInvoker invoker);
}
