package com.newlandnpt.sdk.hiusb.rpc;

import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RegistryCodec {

    private RegistryCodec() {
    }

    public static Map<String, Object> encode(List<HiUsbAppInfo> apps) {
        List<Object> encodedApps = new ArrayList<>();
        for (HiUsbAppInfo app : apps) {
            Map<String, Object> encodedApp = new LinkedHashMap<>();
            encodedApp.put(Protocol.APP_ID, app.appId());
            encodedApp.put(Protocol.APP_NAME, app.appName());
            encodedApp.put(Protocol.APP_VERSION, app.appVersion());
            encodedApp.put(Protocol.API_FINGERPRINT, app.fingerprint());
            List<Object> encodedServices = new ArrayList<>();
            for (HiUsbServiceInfo service : app.services()) {
                Map<String, Object> encodedService = new LinkedHashMap<>();
                encodedService.put(Protocol.SERVICE_ID, service.serviceId());
                encodedService.put(Protocol.SERVICE_CLASS, service.className());
                encodedService.put(Protocol.API_FINGERPRINT, service.fingerprint());
                encodedService.put(Protocol.METHODS, new ArrayList<Object>(service.methodIds()));
                encodedServices.add(encodedService);
            }
            encodedApp.put(Protocol.SERVICES, encodedServices);
            encodedApps.add(encodedApp);
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(Protocol.REGISTRY_APPS, encodedApps);
        return payload;
    }

    public static List<HiUsbAppInfo> decode(Map<String, Object> payload) {
        List<HiUsbAppInfo> apps = new ArrayList<>();
        if (payload == null) {
            return apps;
        }
        List<Object> encodedApps = JsonTrees.asList(payload.get(Protocol.REGISTRY_APPS));
        if (encodedApps == null) {
            return apps;
        }
        for (Object item : encodedApps) {
            Map<String, Object> encodedApp = JsonTrees.asMap(item);
            if (encodedApp == null) {
                throw new RpcProtocolException("app entry is not an object");
            }
            List<HiUsbServiceInfo> services = new ArrayList<>();
            List<Object> encodedServices = JsonTrees.asList(encodedApp.get(Protocol.SERVICES));
            if (encodedServices != null) {
                for (Object serviceItem : encodedServices) {
                    Map<String, Object> encodedService = JsonTrees.asMap(serviceItem);
                    if (encodedService == null) {
                        throw new RpcProtocolException("service entry is not an object");
                    }
                    List<String> methods = new ArrayList<>();
                    List<Object> encodedMethods = JsonTrees.asList(encodedService.get(Protocol.METHODS));
                    if (encodedMethods != null) {
                        for (Object method : encodedMethods) {
                            methods.add(JsonTrees.asString(method));
                        }
                    }
                    services.add(new HiUsbServiceInfo(
                            JsonTrees.asString(encodedService.get(Protocol.SERVICE_ID)),
                            JsonTrees.asString(encodedService.get(Protocol.SERVICE_CLASS)),
                            JsonTrees.asString(encodedService.get(Protocol.API_FINGERPRINT)),
                            methods));
                }
            }
            apps.add(new HiUsbAppInfo(
                    JsonTrees.asString(encodedApp.get(Protocol.APP_ID)),
                    JsonTrees.asString(encodedApp.get(Protocol.APP_NAME)),
                    JsonTrees.asString(encodedApp.get(Protocol.APP_VERSION)),
                    JsonTrees.asString(encodedApp.get(Protocol.API_FINGERPRINT)),
                    services));
        }
        return apps;
    }
}
