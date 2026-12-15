package com.newlandnpt.sdk.hiusb.host;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;

import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

final class PendingRequest {

    private final String requestId;
    private final String sessionId;
    private final Class<? extends HiUsbResponse> responseType;
    private final HiUsbCallback<?> callback;
    private final Executor callbackExecutor;
    private final AtomicBoolean completed = new AtomicBoolean(false);
    private final long submittedAtMillis = System.currentTimeMillis();

    private volatile ScheduledFuture<?> timeoutFuture;

    PendingRequest(String requestId,
                   String sessionId,
                   Class<? extends HiUsbResponse> responseType,
                   HiUsbCallback<?> callback,
                   Executor callbackExecutor) {
        this.requestId = requestId;
        this.sessionId = sessionId;
        this.responseType = responseType;
        this.callback = callback;
        this.callbackExecutor = callbackExecutor;
    }

    String requestId() {
        return requestId;
    }

    String sessionId() {
        return sessionId;
    }

    Class<? extends HiUsbResponse> responseType() {
        return responseType;
    }

    long submittedAtMillis() {
        return submittedAtMillis;
    }

    boolean isCompleted() {
        return completed.get();
    }

    void timeoutFuture(ScheduledFuture<?> future) {
        this.timeoutFuture = future;
    }

    void cancelTimeout() {
        ScheduledFuture<?> future = timeoutFuture;
        if (future != null) {
            future.cancel(false);
        }
    }

    @SuppressWarnings("unchecked")
    void success(HiUsbResponse response) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        cancelTimeout();
        final HiUsbCallback<HiUsbResponse> target = (HiUsbCallback<HiUsbResponse>) callback;
        callbackExecutor.execute(new Runnable() {
            @Override
            public void run() {
                target.onSuccess(response);
            }
        });
    }

    void error(final int code, final String message) {
        if (!completed.compareAndSet(false, true)) {
            return;
        }
        cancelTimeout();
        callbackExecutor.execute(new Runnable() {
            @Override
            public void run() {
                callback.onError(code, message);
            }
        });
    }
}
