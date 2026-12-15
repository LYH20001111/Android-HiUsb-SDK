package com.newlandnpt.sdk.hiusb.api.service;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbMethod;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.QueryRequest;
import com.newlandnpt.sdk.hiusb.api.response.QueryResponse;

public abstract class HiUsbQueryService extends HiUsbServices {

    @HiUsbMethod(id = "query")
    public abstract void query(QueryRequest request,
                               HiUsbCallback<QueryResponse> callback);

    @HiUsbMethod(id = "slowQuery")
    public abstract void slowQuery(QueryRequest request,
                                   HiUsbCallback<QueryResponse> callback);
}


