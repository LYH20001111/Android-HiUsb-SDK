package com.newlandnpt.sdk.hiusb.rpc;

import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RegistryCodecTest {

    @Test
    public void roundTripsRegistry() {
        List<HiUsbAppInfo> apps = new ArrayList<>();
        apps.add(new HiUsbAppInfo("HiUsb", "HiUsb", "1.0.0", "fp-app", Arrays.asList(
                new HiUsbServiceInfo("com.example.HiUsbPaymentService", "com.example.HiUsbPaymentService",
                        "fp-service", Arrays.asList("cardPayment", "refund")),
                new HiUsbServiceInfo("com.example.HiQueryService", "com.example.HiQueryService",
                        "fp-service-2", Arrays.asList("query")))));

        Map<String, Object> payload = RegistryCodec.encode(apps);
        List<HiUsbAppInfo> decoded = RegistryCodec.decode(payload);

        assertEquals(1, decoded.size());
        HiUsbAppInfo app = decoded.get(0);
        assertEquals("HiUsb", app.appId());
        assertEquals("1.0.0", app.appVersion());
        assertEquals("fp-app", app.fingerprint());
        assertEquals(2, app.services().size());

        HiUsbServiceInfo service = app.service("com.example.HiUsbPaymentService");
        assertNotNull(service);
        assertEquals("fp-service", service.fingerprint());
        assertTrue(service.hasMethod("refund"));
        assertEquals(2, service.methodIds().size());
    }

    @Test
    public void decodesEmptyRegistry() {
        List<HiUsbAppInfo> decoded = RegistryCodec.decode(null);
        assertTrue(decoded.isEmpty());
    }
}
