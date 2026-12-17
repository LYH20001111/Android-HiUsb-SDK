package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.HiUsbConnectionState;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;
import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.device.HiUsbDeviceRuntime;
import com.newlandnpt.sdk.hiusb.host.HiUsbHostCore;
import com.newlandnpt.sdk.hiusb.host.HiUsbTransportProvider;
import com.newlandnpt.sdk.hiusb.rpc.Protocol;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbContract;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModules;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;
import com.newlandnpt.sdk.hiusb.transport.fixture.MemoryTransport;

import com.squareup.moshi.Moshi;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class EndToEndTest {

    private static final Executor DIRECT = new Executor() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }
    };

    private HiUsbDeviceRuntime device;
    private HiUsbHostCore host;

    @After
    public void tearDown() {
        if (host != null) {
            host.release();
        }
        if (device != null) {
            device.stop();
        }
    }

    private static HiUsbConfig fastConfig() {
        return HiUsbConfig.builder()
                .rpcTimeoutMillis(400L)
                .handshakeTimeoutMillis(3000L)
                .maxConcurrency(4)
                .build();
    }

    private static HiUsbConfig strictFingerprintConfig() {
        return HiUsbConfig.builder()
                .rpcTimeoutMillis(400L)
                .handshakeTimeoutMillis(3000L)
                .maxConcurrency(4)
                .apiCheckMode(HiUsbConfig.ApiCheckMode.STRICT)
                .build();
    }

    private void start(HiUsbConfig config) {
        start(config, HiUsbModules.contract());
    }

    private void start(HiUsbConfig config, HiUsbContract hostContract) {
        device = HiUsbDeviceRuntime.create(HiUsbModules.contract(), HiUsbModules.appRegistry(), config);
        device.start();
        MemoryTransport[] pair = MemoryTransport.pair();
        final MemoryTransport hostSide = pair[0];
        device.attach(pair[1]);
        host = HiUsbHostCore.create(hostContract, new HiUsbTransportProvider() {
            @Override
            public HiUsbTransport open() {
                return hostSide;
            }

            @Override
            public void release() {
            }
        }, config, DIRECT);
        host.connect();
        awaitConnected(5000L);
    }

    private void awaitConnected(long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            if (host.getConnectionState() == HiUsbConnectionState.CONNECTED) {
                return;
            }
            if (host.getConnectionState() == HiUsbConnectionState.ERROR) {
                fail("connection failed");
            }
            sleep(20L);
        }
        fail("session was not established, state=" + host.getConnectionState());
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static CardPaymentRequest payment(String orderId, long amount) {
        CardPaymentRequest request = new CardPaymentRequest();
        request.orderId = orderId;
        request.amount = amount;
        request.currency = Currency.CNY;
        request.channel = "qr";
        return request;
    }

    private static QueryRequest query(String key, long sleepMillis) {
        QueryRequest request = new QueryRequest();
        request.key = key;
        request.sleepMillis = sleepMillis;
        return request;
    }

    @Test
    public void establishesSessionAndCallsRemoteMethod() throws Exception {
        start(fastConfig());
        assertEquals(HiUsbConnectionState.CONNECTED, host.getConnectionState());
        assertNotNull(host.sessionId());
        assertEquals(host.sessionId(), device.activeSessionId());
        assertEquals(Protocol.MAX_SUPPORTED_VERSION, host.negotiatedProtocolVersion());
        assertEquals(1, host.deviceApps().size());
        assertEquals("HiUsb", host.deviceApps().get(0).appId());

        HiUsbPaymentService service = host.getService(HiUsbPaymentService.class, "HiUsb");
        Result<CardPaymentResponse> result = new Result<>();
        service.cardPayment(payment("A-1", 100L), result);

        assertTrue("callback not invoked", result.await(3000L));
        assertNotNull(result.response);
        assertEquals("TX-A-1", result.response.transactionId);
        assertTrue(result.response.success);
        assertEquals("qr", result.response.message);
        assertEquals(1, result.calls.get());
    }

    @Test
    public void reportsBusinessErrorFromDevice() throws Exception {
        start(fastConfig());
        HiUsbPaymentService service = host.getService(HiUsbPaymentService.class, "HiUsb");
        Result<CardPaymentResponse> result = new Result<>();
        service.cardPayment(payment(null, 100L), result);

        assertTrue(result.await(3000L));
        assertEquals(8001, result.code);
        assertEquals("orderId is required", result.message);
    }

    @Test
    public void convertsBusinessExceptionToInternalError() throws Exception {
        start(fastConfig());
        HiUsbPaymentService service = host.getService(HiUsbPaymentService.class, "HiUsb");
        Result<CardPaymentResponse> result = new Result<>();
        service.cardPayment(payment("boom", 100L), result);

        assertTrue(result.await(3000L));
        assertEquals(HiUsbErrorCode.RPC_INTERNAL_ERROR, result.code);
    }

    @Test
    public void timesOutSingleRequestWithoutAffectingOthers() throws Exception {
        start(fastConfig());
        HiUsbQueryService service = host.getService(HiUsbQueryService.class, "HiUsb");

        Result<QueryResponse> slow = new Result<>();
        service.slowQuery(query("slow", 1500L), slow);
        assertTrue(slow.await(3000L));
        assertEquals(HiUsbErrorCode.RPC_TIMEOUT, slow.code);

        Result<QueryResponse> fast = new Result<>();
        service.query(query("fast", 0L), fast);
        assertTrue(fast.await(2000L));
        assertNotNull(fast.response);
        assertEquals("fast", fast.response.value);
    }

    @Test
    public void rejectsRequestWhenDeviceIsBusy() throws Exception {
        HiUsbConfig busyConfig = HiUsbConfig.builder()
                .rpcTimeoutMillis(6000L)
                .handshakeTimeoutMillis(3000L)
                .maxConcurrency(4)
                .build();
        start(busyConfig);
        HiUsbQueryService service = host.getService(HiUsbQueryService.class, "HiUsb");

        List<Result<QueryResponse>> concurrent = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Result<QueryResponse> result = new Result<>();
            concurrent.add(result);
            service.slowQuery(query("busy-" + i, 900L), result);
        }
        sleep(250L);

        Result<QueryResponse> rejected = new Result<>();
        service.query(query("rejected", 0L), rejected);
        assertTrue(rejected.await(2000L));
        assertEquals(HiUsbErrorCode.RPC_BUSY, rejected.code);

        for (Result<QueryResponse> result : concurrent) {
            assertTrue(result.await(4000L));
            assertNotNull(result.response);
        }
    }

    @Test
    public void deliversCallbackOnlyOnceWhenResponseArrivesLate() throws Exception {
        start(fastConfig());
        HiUsbQueryService service = host.getService(HiUsbQueryService.class, "HiUsb");

        Result<QueryResponse> result = new Result<>();
        service.slowQuery(query("late", 700L), result);
        assertTrue(result.await(2000L));
        assertEquals(HiUsbErrorCode.RPC_TIMEOUT, result.code);

        sleep(900L);
        assertEquals(1, result.calls.get());
    }

    @Test
    public void failsPendingRequestsWhenDisconnected() throws Exception {
        start(fastConfig());
        HiUsbQueryService service = host.getService(HiUsbQueryService.class, "HiUsb");

        Result<QueryResponse> result = new Result<>();
        service.slowQuery(query("disconnect", 900L), result);
        sleep(100L);
        host.disconnect();

        assertTrue(result.await(3000L));
        assertEquals(HiUsbErrorCode.SESSION_CLOSED, result.code);
        assertEquals(HiUsbConnectionState.DISCONNECTED, host.getConnectionState());
    }

    @Test
    public void invalidatesProxyAfterDisconnect() throws Exception {
        start(fastConfig());
        HiUsbPaymentService service = host.getService(HiUsbPaymentService.class, "HiUsb");
        host.disconnect();

        Result<CardPaymentResponse> result = new Result<>();
        service.cardPayment(payment("A-2", 10L), result);
        assertTrue(result.await(2000L));
        assertEquals(HiUsbErrorCode.SESSION_CLOSED, result.code);
    }

    @Test
    public void rejectsServiceWhenFingerprintMismatchInStrictMode() {
        HiUsbContract genuine = HiUsbModules.contract();
        start(strictFingerprintConfig(), new TamperedContract(genuine));
        try {
            host.getService(HiUsbPaymentService.class, "HiUsb");
            fail("expected fingerprint mismatch");
        } catch (HiUsbException expected) {
            assertEquals(HiUsbErrorCode.API_FINGERPRINT_MISMATCH, expected.code());
        }
    }

    @Test
    public void keepsCallingWhenFingerprintDiffersInDefaultMode() throws Exception {
        HiUsbContract genuine = HiUsbModules.contract();
        start(fastConfig(), new TamperedContract(genuine));

        HiUsbPaymentService service = host.getService(HiUsbPaymentService.class, "HiUsb");
        Result<CardPaymentResponse> result = new Result<>();
        service.cardPayment(payment("A-3", 100L), result);

        assertTrue("callback not invoked", result.await(3000L));
        assertNotNull(result.response);
        assertEquals("TX-A-3", result.response.transactionId);
    }

    private static final class Result<T> implements HiUsbCallback<T> {

        private final CountDownLatch latch = new CountDownLatch(1);
        final AtomicInteger calls = new AtomicInteger();
        volatile T response;
        volatile int code;
        volatile String message;

        @Override
        public void onSuccess(T value) {
            response = value;
            calls.incrementAndGet();
            latch.countDown();
        }

        @Override
        public void onError(int errorCode, String errorMessage) {
            code = errorCode;
            message = errorMessage;
            calls.incrementAndGet();
            latch.countDown();
        }

        boolean await(long timeoutMillis) throws InterruptedException {
            return latch.await(timeoutMillis, TimeUnit.MILLISECONDS);
        }
    }

    private static final class TamperedContract implements HiUsbContract {

        private final HiUsbContract delegate;

        TamperedContract(HiUsbContract delegate) {
            this.delegate = delegate;
        }

        @Override
        public List<HiUsbServiceInfo> services() {
            List<HiUsbServiceInfo> tampered = new ArrayList<>();
            for (HiUsbServiceInfo info : delegate.services()) {
                tampered.add(new HiUsbServiceInfo(info.serviceId(), info.className(),
                        "tampered-fingerprint", info.methodIds()));
            }
            return tampered;
        }

        @Override
        public boolean supportsProxy(Class<? extends HiUsbServices> serviceType) {
            return delegate.supportsProxy(serviceType);
        }

        @Override
        public <T extends HiUsbServices> T createProxy(Class<T> serviceType, HiUsbInvoker invoker) {
            return delegate.createProxy(serviceType, invoker);
        }

        @Override
        public void registerAdapters(Moshi.Builder builder) {
            delegate.registerAdapters(builder);
        }
    }

    @Test
    public void exposesConnectionStateTransitions() {
        start(fastConfig());
        assertEquals(HiUsbConnectionState.CONNECTED, host.getConnectionState());
        assertTrue(host.isConnected());
        host.disconnect();
        assertEquals(HiUsbConnectionState.DISCONNECTED, host.getConnectionState());
        assertTrue(!host.isConnected());
    }
}
