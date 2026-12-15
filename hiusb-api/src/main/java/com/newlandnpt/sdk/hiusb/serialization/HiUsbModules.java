package com.newlandnpt.sdk.hiusb.serialization;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class HiUsbModules {

    public static final String INDEX_RESOURCE = "META-INF/hiusb/modules.idx";

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private HiUsbModules() {
    }

    public static HiUsbModule load() {
        List<HiUsbModule> modules = loadAll();
        if (modules.isEmpty()) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED,
                    "no HiUsb module found, check annotation processing configuration");
        }
        return modules.get(0);
    }

    public static List<HiUsbModule> loadAll() {
        List<HiUsbModule> modules = new ArrayList<>();
        Set<String> classNames = new LinkedHashSet<>();
        try {
            Enumeration<URL> resources = classLoader().getResources(INDEX_RESOURCE);
            while (resources.hasMoreElements()) {
                URL url = resources.nextElement();
                readIndex(url, classNames);
            }
        } catch (IOException e) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED,
                    "failed to read module index", e);
        }
        for (String className : classNames) {
            HiUsbModule module = instantiate(className);
            if (module != null) {
                modules.add(module);
            }
        }
        return modules;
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

    private static HiUsbModule instantiate(String className) {
        try {
            Class<?> type = Class.forName(className, true, classLoader());
            Object instance = type.getDeclaredConstructor().newInstance();
            if (!(instance instanceof HiUsbModule)) {
                HiUsbLog.w("HiUsbModules", className + " does not implement HiUsbModule");
                return null;
            }
            return (HiUsbModule) instance;
        } catch (Exception e) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED,
                    "failed to instantiate " + className, e);
        }
    }
}
