package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;

import com.squareup.moshi.Moshi;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class HiUsbModules {

    public static final String CONTRACT_INDEX = "META-INF/hiusb/contract.idx";

    public static final String APP_CONTRACT_INDEX = "META-INF/hiusb/app-contract.idx";

    public static final String APPS_INDEX = "META-INF/hiusb/apps.idx";

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private HiUsbModules() {
    }

    /**
     * 加载业务 API 契约。SDK 自带的契约与业务模块自定义的契约会合并。
     */
    public static HiUsbContract contract() {
        List<HiUsbContract> contracts = new ArrayList<>();
        contracts.addAll(instantiateAll(CONTRACT_INDEX, HiUsbContract.class));
        contracts.addAll(instantiateAll(APP_CONTRACT_INDEX, HiUsbContract.class));
        if (contracts.isEmpty()) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED,
                    "no HiUsb contract found, check annotation processing configuration");
        }
        if (contracts.size() == 1) {
            return contracts.get(0);
        }
        return new CompositeContract(contracts);
    }

    /**
     * 加载设备端应用注册表。只有声明了 {@code @HiUsbApp} 的模块才会有注册表。
     */
    public static HiUsbAppRegistry appRegistry() {
        List<HiUsbAppRegistry> registries = instantiateAll(APPS_INDEX, HiUsbAppRegistry.class);
        if (registries.isEmpty()) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED,
                    "no HiUsb app registry found, declare @HiUsbApp on service implementations");
        }
        if (registries.size() > 1) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED,
                    "multiple HiUsb app registries found: " + registries.size());
        }
        return registries.get(0);
    }

    private static <T> List<T> instantiateAll(String indexResource, Class<T> type) {
        List<T> instances = new ArrayList<>();
        Set<String> classNames = new LinkedHashSet<>();
        try {
            Enumeration<URL> resources = classLoader().getResources(indexResource);
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                readIndex(url, classNames);
            }
        } catch (IOException e) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED,
                    "failed to read " + indexResource, e);
        }
        for (String className : classNames) {
            T instance = instantiate(className, type);
            if (instance != null) {
                instances.add(instance);
            }
        }
        return instances;
    }

    private static ClassLoader classLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader != null ? loader : HiUsbModules.class.getClassLoader();
    }

    private static void readIndex(URL url, Set<String> classNames) throws IOException {
        InputStream input = url.openStream();
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, UTF_8));
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    classNames.add(trimmed);
                }
            }
        } finally {
            reader.close();
        }
    }

    private static <T> T instantiate(String className, Class<T> type) {
        try {
            Class<?> loaded = Class.forName(className, true, classLoader());
            Object instance = loaded.getDeclaredConstructor().newInstance();
            if (!type.isInstance(instance)) {
                HiUsbLog.w("HiUsbModules", className + " does not implement " + type.getName());
                return null;
            }
            return type.cast(instance);
        } catch (Exception e) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED,
                    "failed to instantiate " + className, e);
        }
    }

    private static final class CompositeContract implements HiUsbContract {

        private final List<HiUsbContract> delegates;
        private final List<HiUsbServiceInfo> services;

        CompositeContract(List<HiUsbContract> delegates) {
            this.delegates = delegates;
            Map<String, HiUsbServiceInfo> merged = new LinkedHashMap<>();
            for (HiUsbContract delegate : delegates) {
                for (HiUsbServiceInfo info : delegate.services()) {
                    if (!merged.containsKey(info.serviceId())) {
                        merged.put(info.serviceId(), info);
                    }
                }
            }
            this.services = Collections.unmodifiableList(new ArrayList<>(merged.values()));
        }

        @Override
        public List<HiUsbServiceInfo> services() {
            return services;
        }

        @Override
        public boolean supportsProxy(Class<? extends HiUsbServices> serviceType) {
            for (HiUsbContract delegate : delegates) {
                if (delegate.supportsProxy(serviceType)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public <T extends HiUsbServices> T createProxy(Class<T> serviceType, HiUsbInvoker invoker) {
            for (HiUsbContract delegate : delegates) {
                T proxy = delegate.createProxy(serviceType, invoker);
                if (proxy != null) {
                    return proxy;
                }
            }
            return null;
        }

        @Override
        public void registerAdapters(Moshi.Builder builder) {
            for (HiUsbContract delegate : delegates) {
                delegate.registerAdapters(builder);
            }
        }
    }
}
