package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;
import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbAppRegistry;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbContract;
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

    private static final String APP_ID = "HiUsb";

    private final HiUsbContract contract = HiUsbModules.contract();

    private final HiUsbAppRegistry registry = HiUsbModules.appRegistry();

    @Test
    public void exposesAppMetadata() {
        List<HiUsbAppInfo> apps = registry.apps();
        assertEquals(1, apps.size());
        HiUsbAppInfo app = apps.get(0);
        assertEquals(APP_ID, app.appId());
        assertEquals("HiUsb", app.appName());
        assertEquals("1.0.0", app.appVersion());
        assertNotNull(app.fingerprint());
        assertEquals(64, app.fingerprint().length());
    }

    @Test
    public void exposesAllServices() {
        HiUsbAppInfo app = registry.apps().get(0);
        List<String> serviceIds = new ArrayList<>();
        for (HiUsbServiceInfo info : app.services()) {
            serviceIds.add(info.serviceId());
            assertEquals(64, info.fingerprint().length());
        }
        assertTrue(serviceIds.contains(HiUsbPaymentService.class.getName()));
        assertTrue(serviceIds.contains(HiUsbQueryService.class.getName()));
        assertEquals(2, serviceIds.size());
    }

    @Test
    public void contractCoversDeclaredServices() {
        List<String> serviceIds = new ArrayList<>();
        for (HiUsbServiceInfo info : contract.services()) {
            serviceIds.add(info.serviceId());
        }
        assertTrue(serviceIds.contains(HiUsbPaymentService.class.getName()));
        assertTrue(serviceIds.contains(HiUsbQueryService.class.getName()));
    }

    @Test
    public void contractIsStable() {
        HiUsbContract second = HiUsbModules.contract();
        assertEquals(fingerprintOf(contract, HiUsbPaymentService.class.getName()),
                fingerprintOf(second, HiUsbPaymentService.class.getName()));
    }

    private static String fingerprintOf(HiUsbContract contract, String serviceId) {
        for (HiUsbServiceInfo info : contract.services()) {
            if (serviceId.equals(info.serviceId())) {
                return info.fingerprint();
            }
        }
        return null;
    }

    @Test
    public void createsProxiesWithoutReflection() {
        final List<String> captured = new ArrayList<>();
        HiUsbInvoker invoker = new HiUsbInvoker() {
            @Override
            public void invoke(String serviceId, String methodId, HiUsbRequest request,
                               Class<? extends HiUsbResponse> responseType, HiUsbCallback<?> callback) {
                captured.add(serviceId + "|" + methodId + "|" + responseType.getSimpleName());
            }
        };

        assertTrue(contract.supportsProxy(HiUsbPaymentService.class));
        HiUsbPaymentService service = contract.createProxy(HiUsbPaymentService.class, invoker);
        assertNotNull(service);

        CardPaymentRequest request = new CardPaymentRequest();
        request.orderId = "O-1";
        service.cardPayment(request, null);

        assertEquals(1, captured.size());
        assertEquals(HiUsbPaymentService.class.getName() + "|cardPayment|CardPaymentResponse",
                captured.get(0));
        assertNull(contract.createProxy(UnknownService.class, invoker));
    }

    abstract static class UnknownService extends HiUsbServices {
    }

    @Test
    public void createsServiceInstances() {
        HiUsbServices payment = registry.createService(APP_ID, HiUsbPaymentService.class.getName());
        HiUsbServices query = registry.createService(APP_ID, HiUsbQueryService.class.getName());
        assertTrue(payment instanceof HiUsbPaymentServiceImpl);
        assertTrue(query instanceof HiUsbQueryServiceImpl);
        assertNull(registry.createService("unknown", HiUsbPaymentService.class.getName()));
        assertNull(registry.createService(APP_ID, "unknown.Service"));
    }

    @Test
    public void dispatchesRequestThroughGeneratedCode() {
        PayloadCodec codec = new MoshiPayloadCodec(contract);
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
        HiUsbServices impl = registry.createService(APP_ID, HiUsbPaymentService.class.getName());
        boolean handled = registry.dispatch(APP_ID, HiUsbPaymentService.class.getName(), "cardPayment",
                impl, codec, payload, callback);

        assertTrue(handled);
        assertTrue(result[0] instanceof CardPaymentResponse);
        assertEquals("TX-O-42", ((CardPaymentResponse) result[0]).transactionId);
    }

    @Test
    public void rejectsUnknownMethod() {
        PayloadCodec codec = new MoshiPayloadCodec(contract);
        HiUsbServices impl = registry.createService(APP_ID, HiUsbPaymentService.class.getName());
        boolean handled = registry.dispatch(APP_ID, HiUsbPaymentService.class.getName(), "unknownMethod",
                impl, codec, new LinkedHashMap<String, Object>(), null);
        assertTrue(!handled);
    }

    @Test
    public void registersGeneratedAdapters() throws Exception {
        Moshi.Builder builder = new Moshi.Builder();
        contract.registerAdapters(builder);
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

    @Test
    public void toleratesUnknownEnumValueAndExtraFields() {
        Moshi.Builder builder = new Moshi.Builder();
        contract.registerAdapters(builder);
        com.newlandnpt.sdk.hiusb.generated.CardPaymentRequest_HiUsbJsonAdapter generated =
                new com.newlandnpt.sdk.hiusb.generated.CardPaymentRequest_HiUsbJsonAdapter(builder.build());

        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("orderId", "O-8");
        tree.put("currency", "AUD");
        tree.put("future_field", 42);

        CardPaymentRequest restored = generated.fromJsonValue(tree);

        assertEquals("O-8", restored.orderId);
        // 对端新增的枚举常量降级为 null，而不是抛异常中断这次调用
        assertNull(restored.currency);
        // 对端新增的字段被忽略，本地缺失字段保留默认值
        assertEquals(0L, restored.amount);
        assertNull(restored.channel);
    }
}
