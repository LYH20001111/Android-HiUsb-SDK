package com.newlandnpt.sdk.hiusb.api.model;

import java.util.Collections;
import java.util.List;

public final class HiUsbServiceInfo {

    private final String serviceId;
    private final String className;
    private final String fingerprint;
    private final List<String> methodIds;

    public HiUsbServiceInfo(String serviceId, String className, String fingerprint, List<String> methodIds) {
        this.serviceId = serviceId;
        this.className = className;
        this.fingerprint = fingerprint;
        this.methodIds = methodIds == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(methodIds);
    }

    public String serviceId() {
        return serviceId;
    }

    public String className() {
        return className;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public List<String> methodIds() {
        return methodIds;
    }

    public boolean hasMethod(String methodId) {
        return methodIds.contains(methodId);
    }

    @Override
    public String toString() {
        return "HiUsbServiceInfo{serviceId='" + serviceId + "', fingerprint='" + fingerprint + "'}";
    }
}
