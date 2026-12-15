package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;

@HiUsbApp(id = "HiUsb", name = "HiUsb", version = "1.0.0")
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService {

    @Override
    public void cardPayment(CardPaymentRequest request, HiUsbCallback<CardPaymentResponse> callback) {
        if (request == null || request.orderId == null) {
            callback.onError(8001, "orderId is required");
            return;
        }
        if ("boom".equals(request.orderId)) {
            throw new IllegalStateException("business crash");
        }
        CardPaymentResponse response = new CardPaymentResponse();
        response.transactionId = "TX-" + request.orderId;
        response.success = request.amount > 0;
        response.message = request.channel == null ? "default" : request.channel;
        callback.onSuccess(response);
    }
}
