package com.example.pay;

import com.newlandnpt.sdk.hiusb.api.response.HiUsbResponse;

public class CardPaymentResponse extends HiUsbResponse {

    public String transactionId;

    public boolean success;

    public String message;
}
