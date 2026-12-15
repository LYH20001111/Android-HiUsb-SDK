package com.newlandnpt.sdk.hiusb.api.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明设备端的一个逻辑应用。
 * <p>
 * 标注在 Service 实现类上。相同 id 的多个实现类会被合并为同一个应用，
 * 因此一个应用可以拥有多个 Service，一个 APK 也可以拥有多个应用。
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface HiUsbApp {

    String id();

    String name();

    String version() default "1.0.0";

    boolean enabled() default true;

    /**
     * 该实现类对外提供的 Service。为空时从父类自动推导。
     */
    Class<?>[] services() default {};
}
