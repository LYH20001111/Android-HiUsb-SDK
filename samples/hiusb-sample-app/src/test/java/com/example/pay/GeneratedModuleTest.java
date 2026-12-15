package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;
import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModule;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModules;
import com.newlandnpt.sdk.hiusb.serialization.MoshiPayloadCodec;
import com.newlandnpt.sdk.hiusb.serialization.PayloadCodec;

import com.squareup.moshi.Moshi;

import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GeneratedModuleTest {

    private final HiUsbModule module = HiUsbModules.load();

    @Test
    public void exposesAppMetadata() {
        assertEquals("HiUsb", module.appId());
        assertEquals("HiUsb", module.appName());
        assertEquals("1.0.0", module.appVersion());
        assertNotNull(module.appFingerprint());
        assertEquals(64, module.appFingerprint().length());
    }

    @Test
    public void exposesAllServices() {
        List<String> serviceIds = new ArrayList<>();
        for (HiUsbServiceInfo info : module.services()) {
            serviceIds.add(info.serviceId());
            assertEquals(64, info.fingerprint().length());
        }
        assertTrue(serviceIds.contains(HiUsbPaymentService.class.getName()));
        assertTrue(serviceIds.contains(HiUsbQueryService.class.getName()));
        assertEquals(2, serviceIds.size());
    }

    @Test
    public void factoryAndRegistryAreStable() {
        HiUsbModule second = HiUsbModules.load();
        assertEquals(module.appFingerprint(), second.appFingerprint());
        assertEquals(module.services().get(0).fingerprint(), second.services().get(0).fingerprint());
    }

    @Test
    public void createsProxiesWithoutReflection() {
        final List<String> captured = new ArrayList<>();
        HiUsbInvoker invoker = new HiUsbInvoker() {
            @Override
            public void invoke(String appId, String serviceId, String methodId, HiUsbRequest request,
                               Class<? extends HiUsbResponse> responseType, HiUsbCallback<?> callback) {
                captured.add(appId + "|" + serviceId + "|" + methodId + "|" + responseType.getSimpleName());
            }
        };

        assertTrue(module.supportsProxy(HiUsbPaymentService.class));
        HiUsbPaymentService service = module.createProxy(HiUsbPaymentService.class, invoker);
        assertNotNull(service);

        CardPaymentRequest request = new CardPaymentRequest();
        request.orderId = "O-1";
        service.cardPayment(request, null);

        assertEquals(1, captured.size());
        assertEquals("HiUsb|" + HiUsbPaymentService.class.getName() + "|cardPayment|CardPaymentResponse",
                captured.get(0));
        assertNull(module.createProxy(UnknownService.class, invoker));
    }

    abstract static class UnknownService extends HiUsbServices {
    }

    @Test
    public void createsServiceInstances() {
        HiUsbServices payment = module.createService(HiUsbPaymentService.class.getName());
        HiUsbServices query = module.createService(HiUsbQueryService.class.getName());
        assertTrue(payment instanceof HiUsbPaymentServiceImpl);
        assertTrue(query instanceof HiUsbQueryServiceImpl);
        assertNull(module.createService("unknown.Service"));
    }

    @Test
    public void dispatchesRequestThroughGeneratedCode() {
        PayloadCodec codec = new MoshiPayloadCodec(module);
        CardPaymentRequest request = new CardPaymentRequest();
        request.orderId = "O-42";
        request.amount = 10L;
        request.currency = Currency.USD;
        Map<String, Object> payload = codec.toPayload(request);

        final Object[] result = new Object[1];
        HiUsbCallback<CardPaymentResponse> callback = new HiUsbCallback<CardPaymentResponse>() {
            @Override
            public void onSuccess(CardPaymentResponse response) {
                result[0] = response;
            }

            @Override
            public void onError(int code, String message) {
                result[0] = code;
            }
        };
        HiUsbServices impl = module.createService(HiUsbPaymentService.class.getName());
        boolean handled = module.dispatch(HiUsbPaymentService.class.getName(), "cardPayment", impl, codec, payload, callback);

        assertTrue(handled);
        assertTrue(result[0] instanceof CardPaymentResponse);
        assertEquals("TX-O-42", ((CardPaymentResponse) result[0]).transactionId);
    }

    @Test
    public void rejectsUnknownMethod() {
        PayloadCodec codec = new MoshiPayloadCodec(module);
        HiUsbServices impl = module.createService(HiUsbPaymentService.class.getName());
        boolean handled = module.dispatch(HiUsbPaymentService.class.getName(), "unknownMethod", impl, codec,
                new LinkedHashMap<String, Object>(), null);
        assertTrue(!handled);
    }

    @Test
    public void registersGeneratedAdapters() throws Exception {
        Moshi.Builder builder = new Moshi.Builder();
        module.registerAdapters(builder);
        Moshi configured = builder.build();

        com.newlandnpt.sdk.hiusb.generated.CardPaymentRequest_HiUsbJsonAdapter generated =
                new com.newlandnpt.sdk.hiusb.generated.CardPaymentRequest_HiUsbJsonAdapter(configured);
        assertNotNull(generated);

        CardPaymentRequest request = new CardPaymentRequest();
        request.orderId = "O-7";
        request.currency = Currency.CNY;
        request.channel = "qr";
        request.tags = new ArrayList<>();
        request.tags.add("tag");
        @SuppressWarnings("unchecked")
        Map<String, Object> tree = (Map<String, Object>) generated.toJsonValue(request);
        assertEquals("O-7", tree.get("orderId"));
        assertEquals("CNY", tree.get("currency"));
        assertEquals("qr", tree.get("pay_channel"));
        assertNull(tree.get("channel"));
        assertEquals("tag", ((List<?>) tree.get("tags")).get(0));

        CardPaymentRequest restored = generated.fromJsonValue(tree);
        assertEquals("O-7", restored.orderId);
        assertEquals(Currency.CNY, restored.currency);
        assertEquals("qr", restored.channel);
        assertEquals("tag", restored.tags.get(0));
    }
}
