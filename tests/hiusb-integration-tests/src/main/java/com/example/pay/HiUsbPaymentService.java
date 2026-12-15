package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbMethod;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;

public abstract class HiUsbPaymentService extends HiUsbServices {

    @HiUsbMethod(id = "cardPayment")
    public abstract void cardPayment(CardPaymentRequest request,
                                     HiUsbCallback<CardPaymentResponse> callback);
}
