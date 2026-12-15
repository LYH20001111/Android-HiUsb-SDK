package com.example.hiusb.demo.device;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.QueryRequest;
import com.newlandnpt.sdk.hiusb.api.response.QueryResponse;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService;

@HiUsbApp(id = "HiUsbDemo_01", name = "支付应用 01", services = {HiUsbQueryService.class})
public class HiUsbQueryServiceImpl extends HiUsbQueryService implements AutoCloseable {

    private volatile boolean closed;

    @Override
    public void query(QueryRequest request, HiUsbCallback<QueryResponse> callback) {
        respond("01", request, callback, false);
    }

    @Override
    public void slowQuery(QueryRequest request, HiUsbCallback<QueryResponse> callback) {
        respond("01", request, callback, true);
    }

    private void respond(String prefix, QueryRequest request,
                         HiUsbCallback<QueryResponse> callback, boolean sleep) {
        if (closed) {
            callback.onError(8010, "service is closed");
            return;
        }
        if (sleep && request != null && request.sleepMillis > 0L) {
            try {
                Thread.sleep(request.sleepMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        QueryResponse response = new QueryResponse();
        response.value = prefix + ":" + (request == null ? null : request.key);
        response.handledAt = System.currentTimeMillis();
        response.threadName = Thread.currentThread().getName();
        callback.onSuccess(response);
    }

    @Override
    public void close() {
        closed = true;
    }
}
