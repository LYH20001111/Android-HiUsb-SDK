package com.newlandnpt.sdk.hiusb.api.request;

import com.newlandnpt.sdk.hiusb.api.constants.Currency;

public class PaymentRequest extends HiUsbRequest {

    public String orderId;

    public long amount;

    public Currency currency;

    public String channel;
}


