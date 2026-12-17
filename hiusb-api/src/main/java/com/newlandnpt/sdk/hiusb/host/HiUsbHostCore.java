package com.newlandnpt.sdk.hiusb.host;

import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbConnectionListener;
import com.newlandnpt.sdk.hiusb.api.HiUsbConnectionState;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.spi.HiUsbInvoker;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;
import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbServiceInfo;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.rpc.Envelope;
import com.newlandnpt.sdk.hiusb.rpc.EnvelopeCodec;
import com.newlandnpt.sdk.hiusb.rpc.MessageType;
import com.newlandnpt.sdk.hiusb.rpc.Protocol;
import com.newlandnpt.sdk.hiusb.rpc.ProtocolNegotiator;
import com.newlandnpt.sdk.hiusb.rpc.RegistryCodec;
import com.newlandnpt.sdk.hiusb.rpc.RpcProtocolException;
import com.newlandnpt.sdk.hiusb.rpc.RpcStatus;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbContract;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbSerializationException;
import com.newlandnpt.sdk.hiusb.serialization.MoshiPayloadCodec;
import com.newlandnpt.sdk.hiusb.serialization.PayloadCodec;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class HiUsbHostCore {

    private static final String TAG = "HiUsbHost";

    /** 连续若干个心跳周期没有收到对端任何帧即判定失联 */
    private static final long HEARTBEAT_TIMEOUT_FACTOR = 3L;

    private final HiUsbContract contract;
    private final HiUsbTransportProvider transportProvider;
    private final HiUsbConfig config;
    private final Executor callbackExecutor;
    private final PayloadCodec payloadCodec;
    private final EnvelopeCodec envelopeCodec = new EnvelopeCodec();
    private final ScheduledExecutorService scheduler;
    private final ExecutorService worker;
    private final ConcurrentHashMap<String, PendingRequest> pendingRequests = new ConcurrentHashMap<>();
    private final List<HiUsbConnectionListener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicLong sessionGeneration = new AtomicLong(0L);
    private final Object stateLock = new Object();

    private volatile HiUsbConnectionState state = HiUsbConnectionState.DISCONNECTED;
    private volatile HiUsbTransport transport;
    private volatile String sessionId;
    private volatile String deviceSessionId;
    private volatile int negotiatedProtocolVersion = -1;
    private volatile List<HiUsbAppInfo> deviceApps = Collections.emptyList();
    private volatile ScheduledFuture<?> handshakeTimeout;
    private volatile ScheduledFuture<?> heartbeatWatchdog;
    private volatile long lastDeviceFrameAt;
    private volatile long deviceHeartbeatIntervalMillis;
    private volatile boolean released;

    private HiUsbHostCore(HiUsbContract contract,
                          HiUsbTransportProvider transportProvider,
                          HiUsbConfig config,
                          Executor callbackExecutor) {
        this.contract = contract;
        this.transportProvider = transportProvider;
        this.config = config;
        this.callbackExecutor = callbackExecutor;
        this.payloadCodec = new MoshiPayloadCodec(contract);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(new DaemonThreadFactory("hiusb-host-timer"));
        this.worker = Executors.newSingleThreadExecutor(new DaemonThreadFactory("hiusb-host-worker"));
    }

    public static HiUsbHostCore create(HiUsbContract contract,
                                       HiUsbTransportProvider transportProvider,
                                       HiUsbConfig config,
                                       Executor callbackExecutor) {
        if (contract == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "contract == null");
        }
        if (transportProvider == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "transportProvider == null");
        }
        return new HiUsbHostCore(
                contract,
                transportProvider,
                config == null ? HiUsbConfig.defaults() : config,
                callbackExecutor == null ? new Executor() {
                    @Override
                    public void execute(Runnable command) {
                        command.run();
                    }
                } : callbackExecutor);
    }

    public void connect() {
        synchronized (stateLock) {
            ensureNotReleased();
            if (state == HiUsbConnectionState.CONNECTING || state == HiUsbConnectionState.CONNECTED
                    || state == HiUsbConnectionState.DISCONNECTING) {
                throw new HiUsbException(HiUsbErrorCode.SESSION_INVALID_STATE,
                        "connect() is not allowed in state " + state);
            }
            state = HiUsbConnectionState.CONNECTING;
        }
        final long generation = sessionGeneration.get();
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    doConnect(generation);
                }
            });
        } catch (RejectedExecutionException e) {
            terminate(generation, HiUsbErrorCode.SESSION_INVALID_STATE, "host released", e, true, false);
        }
    }

    private void doConnect(long generation) {
        HiUsbTransport newTransport;
        try {
            newTransport = transportProvider.open();
        } catch (HiUsbException e) {
            HiUsbLog.e(TAG, "open transport failed", e);
            terminate(generation, e.code(), e.getMessage(), e, true, false);
            return;
        } catch (RuntimeException e) {
            HiUsbLog.e(TAG, "open transport failed", e);
            terminate(generation, HiUsbErrorCode.USB_OPEN_FAILED, String.valueOf(e.getMessage()), e, true, false);
            return;
        }
        if (generation != sessionGeneration.get()) {
            newTransport.close();
            return;
        }
        synchronized (stateLock) {
            if (generation != sessionGeneration.get() || state != HiUsbConnectionState.CONNECTING) {
                newTransport.close();
                return;
            }
            transport = newTransport;
        }
        newTransport.start(new HiUsbTransport.Listener() {
            @Override
            public void onFrame(byte[] payload) {
                handleFrame(generation, payload);
            }

            @Override
            public void onClosed(int code, String message, Throwable cause) {
                terminate(generation, HiUsbErrorCode.USB_DISCONNECTED,
                        message == null ? "transport closed" : message, cause, false, false);
            }
        });

        final String newSessionId = UUID.randomUUID().toString();
        synchronized (stateLock) {
            if (generation != sessionGeneration.get()) {
                newTransport.close();
                return;
            }
            sessionId = newSessionId;
            handshakeTimeout = scheduler.schedule(new Runnable() {
                @Override
                public void run() {
                    terminate(generation, HiUsbErrorCode.HANDSHAKE_TIMEOUT,
                            "handshake timeout", null, true, true);
                }
            }, config.handshakeTimeoutMillis(), TimeUnit.MILLISECONDS);
        }
        sendEnvelope(generation, new Envelope()
                .type(MessageType.HANDSHAKE)
                .protocolVersion(Protocol.MAX_SUPPORTED_VERSION)
                .sessionId(newSessionId)
                .requestId(UUID.randomUUID().toString())
                .payloadOf(Protocol.ROLE, Protocol.ROLE_HOST,
                        Protocol.FIELD_MIN_VERSION, Protocol.MIN_SUPPORTED_VERSION,
                        Protocol.FIELD_MAX_VERSION, Protocol.MAX_SUPPORTED_VERSION,
                        "sdkVersion", Protocol.SDK_VERSION));
    }

    public void disconnect() {
        long generation;
        synchronized (stateLock) {
            ensureNotReleased();
            generation = sessionGeneration.get();
            if (state == HiUsbConnectionState.DISCONNECTED) {
                return;
            }
            state = HiUsbConnectionState.DISCONNECTING;
        }
        terminate(generation, HiUsbErrorCode.SESSION_CLOSED, "disconnected by host", null, false, false);
    }

    public void release() {
        synchronized (stateLock) {
            if (released) {
                return;
            }
            released = true;
        }
        long generation = sessionGeneration.get();
        terminate(generation, HiUsbErrorCode.SESSION_CLOSED, "client released", null, false, false);
        scheduler.shutdownNow();
        worker.shutdownNow();
        transportProvider.release();
    }

    public boolean isConnected() {
        return state == HiUsbConnectionState.CONNECTED;
    }

    public HiUsbConnectionState getConnectionState() {
        return state;
    }

    public String sessionId() {
        return sessionId;
    }

    public String deviceSessionId() {
        return deviceSessionId;
    }

    /**
     * 本次会话协商出的协议版本；未连接时为 -1。
     */
    public int negotiatedProtocolVersion() {
        return negotiatedProtocolVersion;
    }

    public List<HiUsbAppInfo> deviceApps() {
        return deviceApps;
    }

    public void addConnectionListener(HiUsbConnectionListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeConnectionListener(HiUsbConnectionListener listener) {
        listeners.remove(listener);
    }

    public <T extends HiUsbServices> T getService(Class<T> serviceType, String appId) {
        if (serviceType == null) {
            throw new IllegalArgumentException("serviceType == null");
        }
        ensureNotReleased();
        String currentSession = sessionId;
        if (state != HiUsbConnectionState.CONNECTED || currentSession == null) {
            throw new HiUsbException(HiUsbErrorCode.SESSION_NOT_ESTABLISHED, "session is not established");
        }
        if (appId == null || appId.isEmpty()) {
            throw new HiUsbException(HiUsbErrorCode.APP_NOT_FOUND, "appId must not be empty");
        }
        if (!contract.supportsProxy(serviceType)) {
            throw new HiUsbException(HiUsbErrorCode.SERVICE_NOT_FOUND,
                    "no generated proxy for " + serviceType.getName());
        }
        String serviceId = serviceType.getName();
        HiUsbServiceInfo local = findLocalService(serviceId);
        if (local == null) {
            throw new HiUsbException(HiUsbErrorCode.SERVICE_NOT_FOUND, "service not declared: " + serviceId);
        }
        HiUsbAppInfo deviceApp = findDeviceApp(appId);
        if (deviceApp == null) {
            throw new HiUsbException(HiUsbErrorCode.APP_NOT_FOUND, "app not provided by device: " + appId);
        }
        HiUsbServiceInfo remote = deviceApp.service(serviceId);
        if (remote == null) {
            throw new HiUsbException(HiUsbErrorCode.SERVICE_NOT_FOUND,
                    "service not provided by app " + appId + ": " + serviceId);
        }
        if (!equalFingerprint(local.fingerprint(), remote.fingerprint())) {
            handleFingerprintMismatch(serviceId);
        }
        return contract.createProxy(serviceType, new SessionInvoker(currentSession, appId));
    }

    /**
     * 指纹只用来判断业务接口是否完全一致。默认策略是告警放行：
     * 两端参数不完全相同属于允许的版本差异，由编解码层按当前版本字段自然容错，
     * 需要严格拦截时可通过 {@link HiUsbConfig#apiCheckMode()} 切到 STRICT。
     */
    private void handleFingerprintMismatch(String serviceId) {
        String message = "api fingerprint mismatch for " + serviceId;
        if (config.apiCheckMode() == HiUsbConfig.ApiCheckMode.STRICT) {
            throw new HiUsbException(HiUsbErrorCode.API_FINGERPRINT_MISMATCH, message);
        }
        HiUsbLog.w(TAG, message + ", calling is still allowed because apiCheckMode=WARN");
    }

    private HiUsbServiceInfo findLocalService(String serviceId) {
        for (HiUsbServiceInfo service : contract.services()) {
            if (serviceId.equals(service.serviceId())) {
                return service;
            }
        }
        return null;
    }

    private HiUsbAppInfo findDeviceApp(String appId) {
        for (HiUsbAppInfo app : deviceApps) {
            if (appId.equals(app.appId())) {
                return app;
            }
        }
        return null;
    }

    private static boolean equalFingerprint(String left, String right) {
        return left != null && left.equals(right);
    }

    private void handleFrame(long generation, byte[] payload) {
        if (generation != sessionGeneration.get()) {
            HiUsbLog.w(TAG, "drop frame from stale session");
            return;
        }
        lastDeviceFrameAt = System.currentTimeMillis();
        Envelope envelope;
        try {
            envelope = envelopeCodec.decode(payload);
        } catch (RpcProtocolException e) {
            HiUsbLog.e(TAG, "failed to decode envelope", e);
            terminate(generation, HiUsbErrorCode.RPC_PROTOCOL_ERROR, e.getMessage(), e, false, false);
            return;
        }
        String incomingSession = envelope.sessionId();
        String currentSession = sessionId;
        if (incomingSession != null && currentSession != null && !incomingSession.equals(currentSession)) {
            HiUsbLog.w(TAG, "drop frame of other session: " + incomingSession);
            return;
        }
        switch (envelope.type()) {
            case HANDSHAKE:
                handleHandshake(generation, envelope);
                break;
            case APP_REGISTRY:
                handleRegistry(generation, envelope);
                break;
            case RESPONSE:
                handleResponse(envelope);
                break;
            case HEARTBEAT:
                // 心跳只用于刷新 lastDeviceFrameAt，无需处理
                break;
            default:
                HiUsbLog.w(TAG, "unexpected message type from device: " + envelope.type());
                break;
        }
    }

    private void handleHandshake(long generation, Envelope envelope) {
        Map<String, Object> payload = envelope.payload();
        ProtocolNegotiator.Range remote = ProtocolNegotiator.readRange(payload);
        if (remote == null) {
            terminate(generation, HiUsbErrorCode.HANDSHAKE_FAILED,
                    "handshake without protocol version range", null, true, false);
            return;
        }
        int negotiated = ProtocolNegotiator.negotiate(Protocol.LOCAL_RANGE, remote);
        if (negotiated == ProtocolNegotiator.INCOMPATIBLE) {
            terminate(generation, HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH,
                    "no common protocol version: host " + Protocol.LOCAL_RANGE.describe()
                            + ", device " + remote.describe(), null, true, false);
            return;
        }
        negotiatedProtocolVersion = negotiated;
        deviceSessionId = envelope.sessionId();
        Object heartbeatInterval = payload == null ? null : payload.get(Protocol.FIELD_HEARTBEAT_INTERVAL);
        // 心跳是可选能力：对端声明了周期才启动看门狗
        deviceHeartbeatIntervalMillis = heartbeatInterval instanceof Number
                ? ((Number) heartbeatInterval).longValue() : 0L;
        if (negotiated != Protocol.MAX_SUPPORTED_VERSION) {
            HiUsbLog.i(TAG, "negotiated protocol version " + negotiated
                    + " with device " + remote.describe());
        }
    }

    private void handleRegistry(long generation, Envelope envelope) {
        if (negotiatedProtocolVersion < 0) {
            terminate(generation, HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH,
                    "handshake not completed", null, true, false);
            return;
        }
        List<HiUsbAppInfo> apps;
        try {
            apps = RegistryCodec.decode(envelope.payload());
        } catch (RpcProtocolException e) {
            terminate(generation, HiUsbErrorCode.RPC_PROTOCOL_ERROR, e.getMessage(), e, false, false);
            return;
        }
        List<HiUsbAppInfo> previousApps = deviceApps;
        deviceApps = apps;
        boolean connected;
        synchronized (stateLock) {
            if (generation != sessionGeneration.get()) {
                deviceApps = previousApps;
                return;
            }
            cancelHandshakeTimeout();
            connected = state == HiUsbConnectionState.CONNECTING;
            if (connected) {
                state = HiUsbConnectionState.CONNECTED;
            }
        }
        if (!connected) {
            return;
        }
        lastDeviceFrameAt = System.currentTimeMillis();
        startHeartbeatWatchdog(generation);
        logFingerprintState(apps);
        final String connectedSession = sessionId;
        for (final HiUsbConnectionListener listener : listeners) {
            callbackExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    listener.onConnected(connectedSession);
                }
            });
        }
    }

    private void logFingerprintState(List<HiUsbAppInfo> remoteApps) {
        if (remoteApps.isEmpty()) {
            HiUsbLog.w(TAG, "device reported no app");
            return;
        }
        int total = 0;
        int mismatched = 0;
        for (HiUsbAppInfo remoteApp : remoteApps) {
            for (HiUsbServiceInfo remote : remoteApp.services()) {
                total++;
                HiUsbServiceInfo local = findLocalService(remote.serviceId());
                if (local == null || !equalFingerprint(local.fingerprint(), remote.fingerprint())) {
                    mismatched++;
                }
            }
        }
        if (mismatched > 0) {
            // 明细留给 getService，这里只报一行汇总，避免连接阶段刷屏
            HiUsbLog.w(TAG, "service fingerprint differs: " + mismatched + "/" + total
                    + " (apiCheckMode=" + config.apiCheckMode() + ")");
        }
    }

    private void handleResponse(Envelope envelope) {
        String requestId = envelope.requestId();
        if (requestId == null) {
            HiUsbLog.w(TAG, "response without requestId is dropped");
            return;
        }
        PendingRequest request = pendingRequests.remove(requestId);
        if (request == null) {
            HiUsbLog.w(TAG, "late or unknown response is dropped: " + requestId);
            return;
        }
        RpcStatus status = envelope.status() == null ? RpcStatus.SUCCESS : envelope.status();
        if (status == RpcStatus.SUCCESS) {
            HiUsbResponse response;
            try {
                response = payloadCodec.fromPayload(envelope.payload(), request.responseType());
            } catch (HiUsbSerializationException e) {
                HiUsbLog.e(TAG, "failed to deserialize response", e);
                request.error(HiUsbErrorCode.DESERIALIZATION_FAILED, String.valueOf(e.getMessage()));
                return;
            }
            request.success(response);
        } else {
            int code = envelope.errorCode() != 0 ? envelope.errorCode() : status.defaultErrorCode();
            request.error(code, envelope.errorMessage() == null ? status.name() : envelope.errorMessage());
        }
    }

    private void sendEnvelope(long generation, Envelope envelope) {
        HiUsbTransport current = transport;
        if (current == null || generation != sessionGeneration.get()) {
            return;
        }
        try {
            current.send(envelopeCodec.encode(envelope));
        } catch (RuntimeException e) {
            HiUsbLog.e(TAG, "send failed", e);
            terminate(generation, HiUsbErrorCode.RPC_SEND_FAILED, String.valueOf(e.getMessage()), e, false, false);
        }
    }

    private void terminate(long generation,
                           int code,
                           String message,
                           Throwable cause,
                           boolean error,
                           boolean onlyWhenConnecting) {
        HiUsbTransport transportToClose;
        List<PendingRequest> drained;
        boolean shouldNotify;
        synchronized (stateLock) {
            if (generation != sessionGeneration.get()) {
                return;
            }
            if (onlyWhenConnecting && state == HiUsbConnectionState.CONNECTED) {
                return;
            }
            sessionGeneration.incrementAndGet();
            transportToClose = transport;
            transport = null;
            drained = new ArrayList<>(pendingRequests.values());
            pendingRequests.clear();
            sessionId = null;
            deviceApps = Collections.emptyList();
            deviceSessionId = null;
            negotiatedProtocolVersion = -1;
            deviceHeartbeatIntervalMillis = 0L;
            cancelHandshakeTimeout();
            cancelHeartbeatWatchdog();
            shouldNotify = state != HiUsbConnectionState.DISCONNECTED || error;
            state = error ? HiUsbConnectionState.ERROR : HiUsbConnectionState.DISCONNECTED;
        }
        for (PendingRequest request : drained) {
            request.error(code, message);
        }
        if (transportToClose != null) {
            transportToClose.close();
        }
        if (!shouldNotify) {
            return;
        }
        for (final HiUsbConnectionListener listener : listeners) {
            callbackExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    if (error) {
                        listener.onError(code, message);
                    } else {
                        listener.onDisconnected(code, message);
                    }
                }
            });
        }
    }

    private void cancelHandshakeTimeout() {
        ScheduledFuture<?> future = handshakeTimeout;
        if (future != null) {
            future.cancel(false);
            handshakeTimeout = null;
        }
    }

    private void startHeartbeatWatchdog(final long generation) {
        cancelHeartbeatWatchdog();
        final long interval = deviceHeartbeatIntervalMillis;
        if (interval <= 0L) {
            return;
        }
        final long timeout = interval * HEARTBEAT_TIMEOUT_FACTOR;
        final long checkInterval = Math.min(interval, 1000L);
        heartbeatWatchdog = scheduler.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                long idle = System.currentTimeMillis() - lastDeviceFrameAt;
                if (idle > timeout) {
                    HiUsbLog.w(TAG, "device heartbeat lost, idle " + idle + "ms");
                    terminate(generation, HiUsbErrorCode.USB_DISCONNECTED,
                            "device heartbeat lost, idle " + idle + "ms", null, false, false);
                }
            }
        }, timeout, checkInterval, TimeUnit.MILLISECONDS);
    }

    private void cancelHeartbeatWatchdog() {
        ScheduledFuture<?> future = heartbeatWatchdog;
        if (future != null) {
            future.cancel(false);
            heartbeatWatchdog = null;
        }
    }

    private void ensureNotReleased() {
        if (released) {
            throw new HiUsbException(HiUsbErrorCode.SESSION_INVALID_STATE, "client has been released");
        }
    }

    private void invoke(final String boundSessionId,
                        String appId,
                        String serviceId,
                        String methodId,
                        HiUsbRequest request,
                        Class<? extends HiUsbResponse> responseType,
                        HiUsbCallback<?> callback) {
        if (callback == null) {
            throw new IllegalArgumentException("callback == null");
        }
        if (request == null) {
            callbackExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    callback.onError(HiUsbErrorCode.RPC_INVALID_REQUEST, "request == null");
                }
            });
            return;
        }
        String currentSession = sessionId;
        if (state != HiUsbConnectionState.CONNECTED || currentSession == null
                || !currentSession.equals(boundSessionId)) {
            callbackExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    callback.onError(HiUsbErrorCode.SESSION_CLOSED, "session is closed");
                }
            });
            return;
        }
        long generation = sessionGeneration.get();
        Map<String, Object> payload;
        try {
            payload = payloadCodec.toPayload(request);
        } catch (HiUsbSerializationException e) {
            HiUsbLog.e(TAG, "failed to serialize request", e);
            callbackExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    callback.onError(HiUsbErrorCode.SERIALIZATION_FAILED, "failed to serialize request");
                }
            });
            return;
        }
        final String requestId = UUID.randomUUID().toString();
        final PendingRequest pending = new PendingRequest(requestId, currentSession, responseType,
                callback, callbackExecutor);
        pendingRequests.put(requestId, pending);
        pending.timeoutFuture(scheduler.schedule(new Runnable() {
            @Override
            public void run() {
                PendingRequest expired = pendingRequests.remove(requestId);
                if (expired != null) {
                    expired.error(HiUsbErrorCode.RPC_TIMEOUT, "rpc timeout");
                }
            }
        }, config.rpcTimeoutMillis(), TimeUnit.MILLISECONDS));

        final Envelope envelope = new Envelope()
                .type(MessageType.REQUEST)
                .protocolVersion(negotiatedProtocolVersion > 0
                        ? negotiatedProtocolVersion : Protocol.MAX_SUPPORTED_VERSION)
                .sessionId(currentSession)
                .requestId(requestId)
                .appId(appId)
                .serviceId(serviceId)
                .methodId(methodId)
                .payload(payload);
        if (transport == null) {
            pendingRequests.remove(requestId);
            pending.error(HiUsbErrorCode.SESSION_CLOSED, "session is closed");
            return;
        }
        // 发送必须离开调用线程：bulkTransfer 是阻塞系统调用，业务方常在 UI 线程发起请求
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    byte[] frame;
                    try {
                        frame = envelopeCodec.encode(envelope);
                    } catch (RuntimeException e) {
                        HiUsbLog.e(TAG, "failed to encode request", e);
                        PendingRequest failed = pendingRequests.remove(requestId);
                        if (failed != null) {
                            failed.error(HiUsbErrorCode.RPC_INTERNAL_ERROR, String.valueOf(e.getMessage()));
                        }
                        return;
                    }
                    sendRequestFrame(generation, requestId, frame);
                }
            });
        } catch (RejectedExecutionException e) {
            pendingRequests.remove(requestId);
            pending.error(HiUsbErrorCode.SESSION_CLOSED, "client released");
        }
    }

    private void sendRequestFrame(long generation, String requestId, byte[] frame) {
        HiUsbTransport current = transport;
        if (current == null || generation != sessionGeneration.get()) {
            PendingRequest pending = pendingRequests.remove(requestId);
            if (pending != null) {
                pending.error(HiUsbErrorCode.SESSION_CLOSED, "session is closed");
            }
            return;
        }
        try {
            current.send(frame);
        } catch (RuntimeException e) {
            HiUsbLog.e(TAG, "failed to send request", e);
            PendingRequest pending = pendingRequests.remove(requestId);
            if (pending != null) {
                pending.error(HiUsbErrorCode.RPC_SEND_FAILED, String.valueOf(e.getMessage()));
            }
            terminate(generation, HiUsbErrorCode.RPC_SEND_FAILED, String.valueOf(e.getMessage()), e, false, false);
        }
    }

    private final class SessionInvoker implements HiUsbInvoker {

        private final String boundSessionId;
        private final String boundAppId;

        SessionInvoker(String boundSessionId, String boundAppId) {
            this.boundSessionId = boundSessionId;
            this.boundAppId = boundAppId;
        }

        @Override
        public void invoke(String serviceId, String methodId, HiUsbRequest request,
                           Class<? extends HiUsbResponse> responseType, HiUsbCallback<?> callback) {
            HiUsbHostCore.this.invoke(boundSessionId, boundAppId, serviceId, methodId, request,
                    responseType, callback);
        }
    }

    private static final class DaemonThreadFactory implements ThreadFactory {

        private final String name;

        DaemonThreadFactory(String name) {
            this.name = name;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        }
    }
}
