package com.example.hiusb.demo.host;

import com.newlandnpt.sdk.hiusb.api.annotation.HiUsbApp;
import com.newlandnpt.sdk.hiusb.api.HiUsbRole;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService;

@HiUsbApp(id = "HiUsbDemo", name = "HiUsb Demo", version = "1.0.0", role = HiUsbRole.HOST,
        services = {HiUsbPaymentService.class, HiUsbQueryService.class})
public class HiUsbHostDemoApp {
}

