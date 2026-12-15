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
import com.newlandnpt.sdk.hiusb.rpc.RegistryCodec;
import com.newlandnpt.sdk.hiusb.rpc.RpcProtocolException;
import com.newlandnpt.sdk.hiusb.rpc.RpcStatus;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModule;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbSerializationException;
import com.newlandnpt.sdk.hiusb.serialization.MoshiPayloadCodec;
import com.newlandnpt.sdk.hiusb.serialization.PayloadCodec;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class HiUsbDeviceRuntime {

    private static final String TAG = "HiUsbDevice";

    private final HiUsbModule module;
    private final HiUsbConfig config;
    private final PayloadCodec payloadCodec;
    private final EnvelopeCodec envelopeCodec = new EnvelopeCodec();
    private final ThreadPoolExecutor businessExecutor;
    private final Object lock = new Object();
    private final List<HiUsbAppInfo> apps;

    private volatile boolean started;
    private volatile DeviceSession activeSession;

    private HiUsbDeviceRuntime(HiUsbModule module, HiUsbConfig config) {
        this.module = module;
        this.config = config == null ? HiUsbConfig.defaults() : config;
        this.payloadCodec = new MoshiPayloadCodec(module);
        this.businessExecutor = new ThreadPoolExecutor(
                this.config.maxConcurrency(),
                this.config.maxConcurrency(),
                30L,
                TimeUnit.SECONDS,
                new SynchronousQueue<Runnable>(),
                new DaemonThreadFactory("hiusb-device-biz"),
                new ThreadPoolExecutor.AbortPolicy());
        this.businessExecutor.allowCoreThreadTimeOut(true);
        this.apps = Collections.singletonList(new HiUsbAppInfo(
                module.appId(), module.appName(), module.appVersion(),
                module.appFingerprint(), module.services()));
    }

    public static HiUsbDeviceRuntime create(HiUsbModule module, HiUsbConfig config) {
        if (module == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_NOT_INITIALIZED, "module == null");
        }
        return new HiUsbDeviceRuntime(module, config);
    }

    public void start() {
        started = true;
        HiUsbLog.i(TAG, "runtime started, app=" + module.appId());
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
        private final Map<String, HiUsbServices> services = new LinkedHashMap<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile String sessionId;

        DeviceSession(HiUsbTransport transport) {
            this.transport = transport;
        }

        void begin() {
            createServices();
            transport.start(this);
        }

        private void createServices() {
            for (HiUsbServiceInfo info : module.services()) {
                try {
                    HiUsbServices service = module.createService(info.serviceId());
                    if (service != null) {
                        services.put(info.serviceId(), service);
                    }
                } catch (RuntimeException e) {
                    HiUsbLog.e(TAG, "failed to create service " + info.serviceId(), e);
                }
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
            int version = envelope.protocolVersion();
            if (envelope.payload() != null && envelope.payload().get(Protocol.FIELD_PROTOCOL_VERSION) instanceof Number) {
                version = ((Number) envelope.payload().get(Protocol.FIELD_PROTOCOL_VERSION)).intValue();
            }
            if (version != Protocol.VERSION) {
                sendError(envelope.requestId(), RpcStatus.INVALID_REQUEST,
                        HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH,
                        "protocol version " + version + " is not supported");
                close(HiUsbErrorCode.PROTOCOL_VERSION_MISMATCH, "protocol version mismatch");
                return;
            }
            String incomingSession = envelope.sessionId();
            if (incomingSession == null) {
                sendError(envelope.requestId(), RpcStatus.INVALID_REQUEST, HiUsbErrorCode.SESSION_INVALID_STATE,
                        "handshake without sessionId");
                return;
            }
            String previousSession = sessionId;
            sessionId = incomingSession;
            if (previousSession != null && !previousSession.equals(incomingSession)) {
                HiUsbLog.i(TAG, "take over session " + previousSession + " with " + incomingSession);
            }
            send(new Envelope()
                    .type(MessageType.HANDSHAKE)
                    .protocolVersion(Protocol.VERSION)
                    .sessionId(sessionId)
                    .requestId(envelope.requestId())
                    .payloadOf(Protocol.ROLE, Protocol.ROLE_DEVICE,
                            Protocol.FIELD_PROTOCOL_VERSION, Protocol.VERSION,
                            "sdkVersion", Protocol.SDK_VERSION));
            send(new Envelope()
                    .type(MessageType.APP_REGISTRY)
                    .protocolVersion(Protocol.VERSION)
                    .sessionId(sessionId)
                    .payload(RegistryCodec.encode(apps)));
            HiUsbLog.i(TAG, "session established: " + sessionId);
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
            if (!module.appId().equals(envelope.appId())) {
                sendError(requestId, RpcStatus.APP_NOT_FOUND, HiUsbErrorCode.APP_NOT_FOUND,
                        "app not found: " + envelope.appId());
                return;
            }
            final String serviceId = envelope.serviceId();
            final HiUsbServices service = serviceId == null ? null : services.get(serviceId);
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
                        dispatch(requestId, serviceId, methodId, service, payload);
                    }
                });
            } catch (RejectedExecutionException e) {
                HiUsbLog.w(TAG, "business pool is exhausted, reject " + requestId);
                sendError(requestId, RpcStatus.BUSY, HiUsbErrorCode.RPC_BUSY, "device is busy");
            }
        }

        private void dispatch(String requestId, String serviceId, String methodId,
                              HiUsbServices service, Map<String, Object> payload) {
            DeviceCallback callback = new DeviceCallback(this, requestId);
            try {
                boolean handled = module.dispatch(serviceId, methodId, service, payloadCodec, payload, callback);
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
                    .protocolVersion(Protocol.VERSION)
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
                    .protocolVersion(Protocol.VERSION)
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
            sessionId = null;
            releaseServices();
            transport.close();
            HiUsbLog.i(TAG, "session closed: code=" + code + ", message=" + message);
        }

        private void releaseServices() {
            for (HiUsbServices service : new ArrayList<>(services.values())) {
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
