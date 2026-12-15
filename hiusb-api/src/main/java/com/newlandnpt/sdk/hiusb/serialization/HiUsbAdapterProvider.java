package com.newlandnpt.sdk.hiusb.serialization;

import com.squareup.moshi.Moshi;

/**
 * 编译期生成代码向 Moshi 注册 JsonAdapter 的入口。
 */
public interface HiUsbAdapterProvider {

    void registerAdapters(Moshi.Builder builder);
}
