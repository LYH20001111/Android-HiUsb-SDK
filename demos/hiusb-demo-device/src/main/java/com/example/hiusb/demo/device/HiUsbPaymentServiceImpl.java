package com.example.hiusb.demo.device;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.PaymentRequest;
import com.newlandnpt.sdk.hiusb.api.response.PaymentResponse;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService;

@HiUsbApp(id = "HiUsbDemo_01", name = "支付应用 01")
public class HiUsbPaymentServiceImpl extends HiUsbPaymentService {

    @Override
    public void cardPayment(PaymentRequest request, HiUsbCallback<PaymentResponse> callback) {
        if (request == null || request.orderId == null) {
            callback.onError(8001, "orderId is required");
            return;
        }
        PaymentResponse response = new PaymentResponse();
        response.transactionId = "TX-" + request.orderId;
        response.success = request.amount > 0L;
        response.message = request.channel == null ? "default" : request.channel;
        HiUsbDeviceDemoActivity.toast("HiUsbDemo_01 收到支付请求: " + request.orderId);

        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        callback.onSuccess(response);
    }
}
