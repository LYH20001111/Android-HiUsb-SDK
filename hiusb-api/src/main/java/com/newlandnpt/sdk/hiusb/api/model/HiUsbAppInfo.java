package com.newlandnpt.sdk.hiusb.api.model;

import java.util.Collections;
import java.util.List;

public final class HiUsbAppInfo {

    private final String appId;
    private final String appName;
    private final String appVersion;
    private final String fingerprint;
    private final List<HiUsbServiceInfo> services;

    public HiUsbAppInfo(String appId,
                        String appName,
                        String appVersion,
                        String fingerprint,
                        List<HiUsbServiceInfo> services) {
        this.appId = appId;
        this.appName = appName;
        this.appVersion = appVersion;
        this.fingerprint = fingerprint;
        this.services = services == null
                ? Collections.<HiUsbServiceInfo>emptyList()
                : Collections.unmodifiableList(services);
    }

    public String appId() {
        return appId;
    }

    public String appName() {
        return appName;
    }

    public String appVersion() {
        return appVersion;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public List<HiUsbServiceInfo> services() {
        return services;
    }

    public HiUsbServiceInfo service(String serviceId) {
        for (HiUsbServiceInfo service : services) {
            if (service.serviceId().equals(serviceId)) {
                return service;
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return "HiUsbAppInfo{appId='" + appId + "', version='" + appVersion + "', services=" + services.size() + "}";
    }
}
