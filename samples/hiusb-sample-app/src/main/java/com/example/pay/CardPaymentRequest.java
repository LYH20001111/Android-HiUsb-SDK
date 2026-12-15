package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.request.HiUsbRequest;
import com.squareup.moshi.Json;

import java.util.List;

public class CardPaymentRequest extends HiUsbRequest {

    public String orderId;

    public long amount;

    public Currency currency;

    @Json(name = "pay_channel")
    public String channel;

    public List<String> tags;
}
