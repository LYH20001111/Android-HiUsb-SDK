package com.example.hiusb.demo.device;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.QueryRequest;
import com.newlandnpt.sdk.hiusb.api.response.QueryResponse;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService;

/**
 * 第二个逻辑应用：与 HiUsbDemo_01 提供同一个 Service，但 appId 独立，
 * 用于验证 Host 端按 appId 选择目标应用。
 */
@HiUsbApp(id = "HiUsbDemo_02", name = "查询应用 02", services = {HiUsbQueryService.class})
public class HiUsbQueryServiceImpl02 extends HiUsbQueryService {

    @Override
    public void query(QueryRequest request, HiUsbCallback<QueryResponse> callback) {
        respond(request, callback, false);
    }

    @Override
    public void slowQuery(QueryRequest request, HiUsbCallback<QueryResponse> callback) {
        respond(request, callback, true);
    }

    private void respond(QueryRequest request, HiUsbCallback<QueryResponse> callback, boolean sleep) {
        if (sleep && request != null && request.sleepMillis > 0L) {
            try {
                Thread.sleep(request.sleepMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        QueryResponse response = new QueryResponse();
        response.value = "02:" + (request == null ? null : request.key);
        response.handledAt = System.currentTimeMillis();
        response.threadName = Thread.currentThread().getName();
        callback.onSuccess(response);
    }
}
