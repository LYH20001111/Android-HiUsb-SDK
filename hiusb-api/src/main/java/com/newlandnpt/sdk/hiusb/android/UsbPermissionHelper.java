package com.newlandnpt.sdk.hiusb.android;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class UsbPermissionHelper {

    static final String ACTION_USB_PERMISSION = "com.newlandnpt.sdk.hiusb.USB_PERMISSION";

    private static final String TAG = "HiUsbUsbPermission";

    private static final long PERMISSION_TIMEOUT_MILLIS = 30_000L;

    private final Context context;
    private final UsbManager usbManager;

    UsbPermissionHelper(Context context, UsbManager usbManager) {
        this.context = context;
        this.usbManager = usbManager;
    }

    void ensureDevicePermission(UsbDevice device) {
        if (usbManager.hasPermission(device)) {
            return;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] granted = new boolean[1];
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (ACTION_USB_PERMISSION.equals(intent.getAction())) {
                    granted[0] = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                    latch.countDown();
                }
            }
        };
        registerReceiver(receiver);
        try {
            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0,
                    new Intent(ACTION_USB_PERMISSION).setPackage(context.getPackageName()),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            usbManager.requestPermission(device, pendingIntent);
            if (!latch.await(PERMISSION_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) || !granted[0]) {
                throw new HiUsbException(HiUsbErrorCode.USB_PERMISSION_DENIED,
                        "usb permission was not granted for " + device.getDeviceName());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HiUsbException(HiUsbErrorCode.USB_PERMISSION_DENIED, "usb permission interrupted", e);
        } finally {
            unregisterReceiver(receiver);
        }
    }

    void ensureAccessoryPermission(UsbAccessory accessory) {
        if (usbManager.hasPermission(accessory)) {
            return;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] granted = new boolean[1];
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context receiverContext, Intent intent) {
                if (ACTION_USB_PERMISSION.equals(intent.getAction())) {
                    granted[0] = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                    latch.countDown();
                }
            }
        };
        registerReceiver(receiver);
        try {
            PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0,
                    new Intent(ACTION_USB_PERMISSION).setPackage(context.getPackageName()),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            usbManager.requestPermission(accessory, pendingIntent);
            if (!latch.await(PERMISSION_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS) || !granted[0]) {
                throw new HiUsbException(HiUsbErrorCode.USB_PERMISSION_DENIED,
                        "usb accessory permission was not granted");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new HiUsbException(HiUsbErrorCode.USB_PERMISSION_DENIED, "usb permission interrupted", e);
        } finally {
            unregisterReceiver(receiver);
        }
    }

    private void registerReceiver(BroadcastReceiver receiver) {
        IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
    }

    private void unregisterReceiver(BroadcastReceiver receiver) {
        try {
            context.unregisterReceiver(receiver);
        } catch (IllegalArgumentException e) {
            HiUsbLog.w(TAG, "receiver was already unregistered");
        }
    }

    void release() {
    }
}
