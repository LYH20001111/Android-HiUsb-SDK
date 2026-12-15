package com.newlandnpt.sdk.hiusb.api.service;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbMethod;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.request.PaymentRequest;
import com.newlandnpt.sdk.hiusb.api.response.PaymentResponse;

public abstract class HiUsbPaymentService extends HiUsbServices {

    @HiUsbMethod(id = "cardPayment")
    public abstract void cardPayment(PaymentRequest request,
                                     HiUsbCallback<PaymentResponse> callback);
}


