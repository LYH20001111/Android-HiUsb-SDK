package com.newlandnpt.sdk.hiusb.android;

import android.content.Context;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbManager;
import android.os.ParcelFileDescriptor;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;
import com.newlandnpt.sdk.hiusb.transport.StreamTransport;

import java.io.FileInputStream;
import java.io.FileOutputStream;

final class AoaAccessoryTransport {

    private AoaAccessoryTransport() {
    }

    static HiUsbTransport open(Context context, UsbAccessory accessory) {
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "UsbManager is unavailable");
        }
        new UsbPermissionHelper(context, usbManager).ensureAccessoryPermission(accessory);
        ParcelFileDescriptor descriptor = usbManager.openAccessory(accessory);
        if (descriptor == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "openAccessory returned null");
        }
        return new StreamTransport(
                new FileInputStream(descriptor.getFileDescriptor()),
                new FileOutputStream(descriptor.getFileDescriptor()),
                "aoa-accessory",
                descriptor);
    }
}
