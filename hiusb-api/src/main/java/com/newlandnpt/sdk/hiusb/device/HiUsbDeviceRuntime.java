package com.newlandnpt.sdk.hiusb.device;

import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;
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
import com.newlandnpt.sdk.hiusb.serialization.HiUsbAppRegistry;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbContract;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbSerializationException;
import com.newlandnpt.sdk.hiusb.serialization.MoshiPayloadCodec;
import com.newlandnpt.sdk.hiusb.serialization.PayloadCodec;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class HiUsbDeviceRuntime {

    private static final String TAG = "HiUsbDevice";

    private final HiUsbContract contract;
    private final HiUsbAppRegistry registry;
    private final HiUsbConfig config;
    private final PayloadCodec payloadCodec;
    private final EnvelopeCodec envelopeCodec = new EnvelopeCodec();
    private final ThreadPoolExecutor businessExecutor;
    private final ScheduledExecutorService timer;
    private final Object lock = new Object();
    private final List<HiUsbAppInfo> apps;

    private volatile boolean started;
    private volatile DeviceSession activeSession;

    private HiUsbDeviceRuntime(HiUsbContract contract, HiUsbAppRegistry registry, HiUsbConfig config) {
        this.contract = contract;
        this.registry = registry;
        this.config = config == null ? HiUsbConfig.defaults() : config;
        this.payloadCodec = new MoshiPayloadCodec(contract);
        this.businessExecutor = new ThreadPoolExecutor(
                this.config.maxConcurrency(),
                this.config.maxConcurrency(),
                30L,
                TimeUnit.SECONDS,
                new SynchronousQueue<Runnable>(),
                new DaemonThreadFactory("hiusb-device-biz"),
                new ThreadPoolExecutor.AbortPolicy());
        this.businessExecutor.allowCoreThreadTimeOut(true);
        this.timer = Executors.newSingleThreadScheduledExecutor(new DaemonThreadFactory("hiusb-device-timer"));
        this.apps = Collections.unmodifiableList(new ArrayList<>(registry.apps()));
    }

    public static HiUsbDeviceRuntime create(HiUsbContract contract,
                                            HiUsbAppRegistry registry,
                                            HiUsbConfig config) {
        if (contract == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "contract == null");
        }
        if (registry == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "registry == null");
        }
        return new HiUsbDeviceRuntime(contract, registry, config);
    }

    public void start() {
        started = true;
        HiUsbLog.i(TAG, "runtime started, apps=" + apps.size());
    }

    public void stop() {
        started = false;
        DeviceSession session;
        synchronized (lock) {
            session = activeSession;
            activeSession = null;
        }
        if (session != null) {
            session.close(HiUsbErrorCode.SESSION_CLOSED, "runtime stopped");
        }
        businessExecutor.shutdownNow();
        timer.shutdownNow();
    }

    public boolean isStarted() {
        return started;
    }

    public String activeSessionId() {
        DeviceSession session = activeSession;
        return session == null ? null : session.sessionId;
    }

    public void attach(HiUsbTransport transport) {
        if (transport == null) {
            throw new IllegalArgumentException("transport == null");
        }
        if (!started) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "runtime is not started");
        }
        DeviceSession previous;
        DeviceSession session = new DeviceSession(transport);
        synchronized (lock) {
            previous = activeSession;
            activeSession = session;
        }
        if (previous != null) {
            HiUsbLog.w(TAG, "new session replaces active session " + previous.sessionId);
            previous.close(HiUsbErrorCode.SESSION_CLOSED, "session replaced by new connection");
        }
        session.begin();
    }

    private void onSessionClosed(DeviceSession session, int code, String message) {
        synchronized (lock) {
            if (activeSession == session) {
                activeSession = null;
            }
        }
        session.closeInternal(code, message);
    }

    private final class DeviceSession implements HiUsbTransport.Listener {

        private final HiUsbTransport transport;
        private final Map<String, Map<String, HiUsbServices>> services = new LinkedHashMap<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile String sessionId;
        /** 本会话使用的协议版本；握手完成前等于本端最高版本 */
        private volatile int sessionProtocolVersion = Protocol.MAX_SUPPORTED_VERSION;
        private volatile ScheduledFuture<?> heartbeat;

        DeviceSession(HiUsbTransport transport) {
            this.transport = transport;
        }

        void begin() {
            createServices();
            transport.start(this);
        }

        private void createServices() {
            for (HiUsbAppInfo app : apps) {
                Map<String, HiUsbServices> appServices = new LinkedHashMap<>();
                for (HiUsbServiceInfo info : app.services()) {
                    try {
                        HiUsbServices service = registry.createService(app.appId(), info.serviceId());
                        if (service != null) {
                            appServices.put(info.serviceId(), service);
                        }
                    } catch (RuntimeException e) {
                        HiUsbLog.e(TAG, "failed to create service " + app.appId() + "/" + info.serviceId(), e);
                    }
                }
                services.put(app.appId(), appServices);
            }
        }

        @Override
        public void onFrame(byte[] payload) {
            if (closed.get()) {
                return;
            }
            Envelope envelope;
            try {
                envelope = envelopeCodec.decode(payload);
            } catch (RpcProtocolException e) {
                HiUsbLog.e(TAG, "failed to decode envelope", e);
                close(HiUsbErrorCode.RPC_PROTOCOL_ERROR, e.getMessage());
                return;
            }
            // 握手不参与 session 校验：主机重连时会带来新的 sessionId，必须允许接管旧会话
            if (envelope.type() == MessageType.HANDSHAKE) {
                handleHandshake(envelope);
                return;
            }
            if (envelope.sessionId() != null && sessionId != null
                    && !envelope.sessionId().equals(sessionId)) {
                HiUsbLog.w(TAG, "drop frame from other session: " + envelope.sessionId());
                return;
            }
            switch (envelope.type()) {
                case REQUEST:
                    handleRequest(envelope);
                    break;
                default:
                    HiUsbLog.w(TAG, "unexpected message type from host: " + envelope.type());
                    break;
            }
        }

        private void handleHandshake(Envelope envelope) {
            ProtocolNegotiator.Range remote = ProtocolNegotiator.readRange(envelope.payload());
            if (remote == null) {
                sendError(envelope.requestId(), RpcStatus.INVALID_REQUEST, HiUsbErrorCode.HANDSHAKE_FAILED,
                        "handshake without protocol version range");
                close(HiUsbErrorCode.HANDSHAKE_FAILED, "handshake without protocol version range");
                return;
            }
            int negotiated = ProtocolNegotiator.negotiate(Protocol.LOCAL_RANGE, remote);
            if (negotiated == ProtocolNegotiator.INCOMPATIBLE) {
                String message = "no common protocol version: device " + Protocol.LOCAL_RANGE.describe()
                        + ", host " + remote.describe();
                sendError(envelope.requestId(), RpcStatus.INVALID_REQUEST,
                        HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH, message);
                close(HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH, message);
                return;
            }
            String incomingSession = envelope.sessionId();
            if (incomingSession == null) {
                sendError(envelope.requestId(), RpcStatus.INVALID_REQUEST, HiUsbErrorCode.SESSION_INVALID_STATE,
                        "handshake without sessionId");
                return;
            }
            sessionProtocolVersion = negotiated;
            String previousSession = sessionId;
            sessionId = incomingSession;
            if (previousSession != null && !previousSession.equals(incomingSession)) {
                HiUsbLog.i(TAG, "take over session " + previousSession + " with " + incomingSession);
            }
            send(new Envelope()
                    .type(MessageType.HANDSHAKE)
                    .protocolVersion(sessionProtocolVersion)
                    .sessionId(sessionId)
                    .requestId(envelope.requestId())
                    .payloadOf(Protocol.ROLE, Protocol.ROLE_DEVICE,
                            Protocol.FIELD_MIN_VERSION, Protocol.MIN_SUPPORTED_VERSION,
                            Protocol.FIELD_MAX_VERSION, Protocol.MAX_SUPPORTED_VERSION,
                            Protocol.FIELD_HEARTBEAT_INTERVAL, config.heartbeatIntervalMillis(),
                            "sdkVersion", Protocol.SDK_VERSION));
            send(new Envelope()
                    .type(MessageType.APP_REGISTRY)
                    .protocolVersion(sessionProtocolVersion)
                    .sessionId(sessionId)
                    .payload(RegistryCodec.encode(apps)));
            startHeartbeat();
            HiUsbLog.i(TAG, "session established: " + sessionId + ", protocol " + sessionProtocolVersion);
        }

        /** 定期发送心跳，主机侧据此判断设备端是否还存活（被强杀时不会有任何关闭通知） */
        private void startHeartbeat() {
            stopHeartbeat();
            final long interval = config.heartbeatIntervalMillis();
            final String boundSessionId = sessionId;
            heartbeat = HiUsbDeviceRuntime.this.timer.scheduleWithFixedDelay(new Runnable() {
                @Override
                public void run() {
                    if (closed.get() || !boundSessionId.equals(sessionId)) {
                        return;
                    }
                    send(new Envelope()
                            .type(MessageType.HEARTBEAT)
                            .protocolVersion(sessionProtocolVersion)
                            .sessionId(boundSessionId));
                }
            }, interval, interval, TimeUnit.MILLISECONDS);
        }

        private void stopHeartbeat() {
            ScheduledFuture<?> future = heartbeat;
            if (future != null) {
                future.cancel(false);
                heartbeat = null;
            }
        }

        private void handleRequest(final Envelope envelope) {
            final String requestId = envelope.requestId();
            if (requestId == null) {
                HiUsbLog.w(TAG, "request without requestId is dropped");
                return;
            }
            if (sessionId == null) {
                sendError(requestId, RpcStatus.INVALID_REQUEST, HiUsbErrorCode.SESSION_NOT_ESTABLISHED,
                        "handshake not completed");
                return;
            }
            if (!moduleAppExists(envelope.appId())) {
                sendError(requestId, RpcStatus.APP_NOT_FOUND, HiUsbErrorCode.APP_NOT_FOUND,
                        "app not found: " + envelope.appId());
                return;
            }
            final String appId = envelope.appId();
            final Map<String, HiUsbServices> appServices = services.get(appId);
            final String serviceId = envelope.serviceId();
            final HiUsbServices service = serviceId == null || appServices == null
                    ? null : appServices.get(serviceId);
            if (service == null) {
                sendError(requestId, RpcStatus.METHOD_NOT_FOUND, HiUsbErrorCode.SERVICE_NOT_FOUND,
                        "service not found: " + serviceId);
                return;
            }
            final String methodId = envelope.methodId();
            final Map<String, Object> payload = envelope.payload();
            try {
                businessExecutor.execute(new Runnable() {
                    @Override
                    public void run() {
                        dispatch(appId, requestId, serviceId, methodId, service, payload);
                    }
                });
            } catch (RejectedExecutionException e) {
                HiUsbLog.w(TAG, "business pool is exhausted, reject " + requestId);
                sendError(requestId, RpcStatus.BUSY, HiUsbErrorCode.RPC_BUSY, "device is busy");
            }
        }

        private boolean moduleAppExists(String appId) {
            if (appId == null) {
                return false;
            }
            for (HiUsbAppInfo app : apps) {
                if (appId.equals(app.appId())) {
                    return true;
                }
            }
            return false;
        }

        private void dispatch(String appId, String requestId, String serviceId, String methodId,
                              HiUsbServices service, Map<String, Object> payload) {
            DeviceCallback callback = new DeviceCallback(this, requestId);
            try {
                boolean handled = registry.dispatch(appId, serviceId, methodId, service, payloadCodec, payload, callback);
                if (!handled) {
                    sendError(requestId, RpcStatus.METHOD_NOT_FOUND, HiUsbErrorCode.RPC_METHOD_NOT_FOUND,
                            "method not found: " + serviceId + "#" + methodId);
                }
            } catch (Throwable t) {
                HiUsbLog.e(TAG, "business method failed: " + serviceId + "#" + methodId, t);
                callback.onError(HiUsbErrorCode.RPC_INTERNAL_ERROR, String.valueOf(t.getMessage()));
            }
        }

        void sendError(String requestId, RpcStatus status, int code, String message) {
            Envelope response = new Envelope()
                    .type(MessageType.RESPONSE)
                    .protocolVersion(sessionProtocolVersion)
                    .sessionId(sessionId)
                    .requestId(requestId)
                    .status(status)
                    .errorCode(code)
                    .errorMessage(message);
            send(response);
        }

        void sendSuccess(String requestId, Object response) {
            Map<String, Object> payload;
            try {
                payload = response == null ? null : payloadCodec.toPayload(response);
            } catch (HiUsbSerializationException e) {
                HiUsbLog.e(TAG, "failed to serialize response", e);
                sendError(requestId, RpcStatus.INTERNAL_ERROR, HiUsbErrorCode.SERIALIZATION_FAILED,
                        String.valueOf(e.getMessage()));
                return;
            }
            send(new Envelope()
                    .type(MessageType.RESPONSE)
                    .protocolVersion(sessionProtocolVersion)
                    .sessionId(sessionId)
                    .requestId(requestId)
                    .status(RpcStatus.SUCCESS)
                    .errorCode(HiUsbErrorCode.SUCCESS)
                    .payload(payload));
        }

        void send(Envelope envelope) {
            if (closed.get()) {
                HiUsbLog.w(TAG, "drop outgoing message of closed session");
                return;
            }
            synchronized (lock) {
                if (activeSession != this) {
                    HiUsbLog.w(TAG, "drop outgoing message of stale session");
                    return;
                }
                try {
                    transport.send(envelopeCodec.encode(envelope));
                } catch (RuntimeException e) {
                    HiUsbLog.e(TAG, "failed to send message", e);
                    onSessionClosed(this, HiUsbErrorCode.USB_TRANSFER_FAILED,
                            String.valueOf(e.getMessage()));
                }
            }
        }

        @Override
        public void onClosed(int code, String message, Throwable cause) {
            HiUsbLog.i(TAG, "transport closed: " + message);
            onSessionClosed(this, HiUsbErrorCode.SESSION_CLOSED, message);
        }

        void close(int code, String message) {
            onSessionClosed(this, code, message);
        }

        void closeInternal(int code, String message) {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            stopHeartbeat();
            sessionId = null;
            sessionProtocolVersion = Protocol.MAX_SUPPORTED_VERSION;
            releaseServices();
            transport.close();
            HiUsbLog.i(TAG, "session closed: code=" + code + ", message=" + message);
        }

        private void releaseServices() {
            List<HiUsbServices> all = new ArrayList<>();
            for (Map<String, HiUsbServices> appServices : services.values()) {
                all.addAll(appServices.values());
            }
            for (HiUsbServices service : all) {
                if (service instanceof AutoCloseable) {
                    try {
                        ((AutoCloseable) service).close();
                    } catch (Exception e) {
                        HiUsbLog.w(TAG, "failed to close service " + service.getClass().getName());
                    }
                }
            }
            services.clear();
        }
    }

    private static final class DeviceCallback implements HiUsbCallback<Object> {

        private final DeviceSession session;
        private final String requestId;
        private final AtomicBoolean completed = new AtomicBoolean(false);

        DeviceCallback(DeviceSession session, String requestId) {
            this.session = session;
            this.requestId = requestId;
        }

        @Override
        public void onSuccess(Object response) {
            if (!completed.compareAndSet(false, true)) {
                return;
            }
            session.sendSuccess(requestId, response);
        }

        @Override
        public void onError(int code, String message) {
            if (!completed.compareAndSet(false, true)) {
                return;
            }
            session.sendError(requestId, RpcStatus.BUSINESS_ERROR, code, message);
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
