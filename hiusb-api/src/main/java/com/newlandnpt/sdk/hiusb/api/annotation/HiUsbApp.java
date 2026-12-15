package com.newlandnpt.sdk.hiusb.api.annotation;

import com.newlandnpt.sdk.hiusb.api.HiUsbRole;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface HiUsbApp {

    String id();

    String name();

    String version() default "1.0.0";

    HiUsbRole role() default HiUsbRole.DEVICE;

    boolean enabled() default true;

    Class<?>[] services() default {};
}
