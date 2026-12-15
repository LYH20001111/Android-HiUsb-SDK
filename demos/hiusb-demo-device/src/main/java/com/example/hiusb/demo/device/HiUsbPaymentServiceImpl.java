package com.example.hiusb.demo.device;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService;
import com.newlandnpt.sdk.hiusb.api.request.PaymentRequest;
import com.newlandnpt.sdk.hiusb.api.response.PaymentResponse;

@HiUsbApp(id = "HiUsbDemo", name = "HiUsb Demo", version = "1.0.0",
        services = {HiUsbPaymentService.class, HiUsbQueryService.class})
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService {

    @Override
    public void cardPayment(PaymentRequest request, HiUsbCallback<PaymentResponse> callback) {
        HiUsbDeviceDemoActivity.toast("HiUsbPaymentServiceImpl cardPayment");
        if (request == null || request.orderId == null) {
            callback.onError(8001, "orderId is required");
            return;
        }
        if ("boom".equals(request.orderId)) {
            throw new IllegalStateException("business crash");
        }
        HiUsbDeviceDemoActivity.toast("收到支付请求: " + request.orderId
                + ", 金额 " + request.amount + " " + request.currency);
        PaymentResponse response = new PaymentResponse();
        response.transactionId = "TX-" + request.orderId;
        response.success = request.amount > 0L;
        response.message = "paid " + request.amount + " " + request.currency;
        callback.onSuccess(response);
    }
}

