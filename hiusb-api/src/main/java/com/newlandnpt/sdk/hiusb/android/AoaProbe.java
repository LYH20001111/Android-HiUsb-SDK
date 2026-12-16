package com.newlandnpt.sdk.hiusb.android;

import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;

/**
 * AOA 能力探测：普通模式下的设备无法从描述符判断是否支持 AOA，
 * 只能发一次 GET_PROTOCOL，只有应答版本 >= 1 的设备才是可连接的对端。
 * USB 网卡、Hub、U 盘等设备对该请求会 STALL 或超时，据此剔除。
 */
final class AoaProbe {

    static boolean isAccessory(UsbDevice device) {
        return device != null
                && device.getVendorId() == AoaProtocol.GOOGLE_VID
                && (device.getProductId() == AoaProtocol.ACCESSORY_PID
                || device.getProductId() == AoaProtocol.ACCESSORY_PID_WITH_AUDIO);
    }

    /**
     * 未授权时 openDevice 返回 null，无法判定，按“不支持”处理；
     * 调用方需要自行决定是否把未授权设备保留为候选。
     */
    static boolean supportsAccessory(UsbManager usbManager, UsbDevice device) {
        if (usbManager == null || device == null || !usbManager.hasPermission(device)) {
            return false;
        }
        UsbDeviceConnection connection = usbManager.openDevice(device);
        if (connection == null) {
            return false;
        }
        try {
            byte[] protocol = new byte[2];
            int read = connection.controlTransfer(AoaProtocol.DIRECTION_IN,
                    AoaProtocol.REQUEST_GET_PROTOCOL, 0, 0, protocol, protocol.length,
                    AoaProtocol.PROBE_TIMEOUT_MILLIS);
            if (read < 0) {
                return false;
            }
            int version = (protocol[0] & 0xFF) | ((protocol[1] & 0xFF) << 8);
            return version >= 1;
        } finally {
            connection.close();
        }
    }

    private AoaProbe() {
    }
}
