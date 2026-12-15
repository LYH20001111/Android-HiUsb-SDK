package com.newlandnpt.sdk.hiusb.android;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;

import java.nio.charset.Charset;
import java.util.Locale;

final class AoaHostTransportProvider implements com.newlandnpt.sdk.hiusb.host.HiUsbTransportProvider {

    private static final String TAG = "HiUsbAoaHost";

    private static final Charset UTF_8 = Charset.forName("UTF-8");

    private final android.content.Context context;
    private final android.hardware.usb.UsbManager usbManager;
    private final android.hardware.usb.UsbDevice targetDevice;
    private final UsbPermissionHelper permissionHelper;

    private volatile android.hardware.usb.UsbDeviceConnection connection;

    AoaHostTransportProvider(android.content.Context context,
                             android.hardware.usb.UsbDevice device) {
        this.context = context.getApplicationContext();
        this.usbManager = (android.hardware.usb.UsbManager) this.context.getSystemService(
                android.content.Context.USB_SERVICE);
        this.targetDevice = device;
        this.permissionHelper = new UsbPermissionHelper(this.context, this.usbManager);
    }

    @Override
    public com.newlandnpt.sdk.hiusb.transport.HiUsbTransport open() {
        if (usbManager == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "UsbManager is unavailable");
        }
        permissionHelper.ensureDevicePermission(targetDevice);
        HiUsbLog.i(TAG, "switching to accessory mode: " + describe(targetDevice));
        switchToAccessoryMode(targetDevice);
        android.hardware.usb.UsbDevice accessoryDevice = awaitAccessoryDevice();
        permissionHelper.ensureDevicePermission(accessoryDevice);

        android.hardware.usb.UsbDeviceConnection opened = usbManager.openDevice(accessoryDevice);
        if (opened == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "openDevice returned null");
        }
        connection = opened;

        android.hardware.usb.UsbEndpoint in = null;
        android.hardware.usb.UsbEndpoint out = null;
        for (int i = 0; i < accessoryDevice.getInterfaceCount(); i++) {
            android.hardware.usb.UsbInterface usbInterface = accessoryDevice.getInterface(i);
            if (!opened.claimInterface(usbInterface, true)) {
                continue;
            }
            for (int e = 0; e < usbInterface.getEndpointCount(); e++) {
                android.hardware.usb.UsbEndpoint endpoint = usbInterface.getEndpoint(e);
                if (endpoint.getType() != android.hardware.usb.UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    continue;
                }
                if (endpoint.getDirection() == android.hardware.usb.UsbConstants.USB_DIR_IN) {
                    in = endpoint;
                } else {
                    out = endpoint;
                }
            }
            if (in != null && out != null) {
                break;
            }
        }
        if (in == null || out == null) {
            opened.close();
            connection = null;
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "bulk endpoints are unavailable");
        }
        return new com.newlandnpt.sdk.hiusb.transport.StreamTransport(
                new UsbBulkStreams.InputStreamImpl(opened, in),
                new UsbBulkStreams.OutputStreamImpl(opened, out),
                "aoa-host");
    }

    private void switchToAccessoryMode(android.hardware.usb.UsbDevice device) {
        android.hardware.usb.UsbDeviceConnection control = usbManager.openDevice(device);
        if (control == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_OPEN_FAILED, "control connection failed");
        }
        try {
            byte[] protocol = new byte[2];
            int read = control.controlTransfer(AoaProtocol.DIRECTION_IN, AoaProtocol.REQUEST_GET_PROTOCOL,
                    0, 0, protocol, protocol.length, 2000);
            if (read < 0) {
                throw new HiUsbException(HiUsbErrorCode.USB_ACCESSORY_UNAVAILABLE,
                        "device " + describe(device) + " did not answer AOA GET_PROTOCOL, errno=" + read
                                + " (-32=STALL, -110=timeout); the target is not an AOA-capable Android device");
            }
            int version = (protocol[0] & 0xFF) | ((protocol[1] & 0xFF) << 8);
            if (version < 1) {
                throw new HiUsbException(HiUsbErrorCode.USB_ACCESSORY_UNAVAILABLE,
                        "device " + describe(device) + " reported AOA protocol version " + version
                                + " which is not supported");
            }
            sendString(control, AoaProtocol.STRING_MANUFACTURER, AoaProtocol.MANUFACTURER);
            sendString(control, AoaProtocol.STRING_MODEL, AoaProtocol.MODEL);
            sendString(control, AoaProtocol.STRING_DESCRIPTION, AoaProtocol.DESCRIPTION);
            sendString(control, AoaProtocol.STRING_VERSION, AoaProtocol.VERSION);
            sendString(control, AoaProtocol.STRING_URI, AoaProtocol.URI);
            sendString(control, AoaProtocol.STRING_SERIAL, AoaProtocol.SERIAL);
            int started = control.controlTransfer(AoaProtocol.DIRECTION_OUT, AoaProtocol.REQUEST_START,
                    0, 0, null, 0, 2000);
            if (started < 0) {
                HiUsbLog.w(TAG, "ACCESSORY_START failed, the device may already be an accessory");
            }
        } finally {
            control.close();
        }
    }

    private void sendString(android.hardware.usb.UsbDeviceConnection control, int index, String value) {
        byte[] data = value.getBytes(UTF_8);
        control.controlTransfer(AoaProtocol.DIRECTION_OUT, AoaProtocol.REQUEST_SEND_STRING, 0, index,
                data, data.length, 2000);
    }

    private static String describe(android.hardware.usb.UsbDevice device) {
        String productName = device.getProductName();
        return String.format(Locale.US, "%s %04x:%04x %s", device.getDeviceName(),
                device.getVendorId(), device.getProductId(),
                productName == null ? "unknown product" : productName);
    }

    private android.hardware.usb.UsbDevice awaitAccessoryDevice() {
        long deadline = System.currentTimeMillis() + AoaProtocol.ACCESSORY_ATTACH_TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < deadline) {
            for (android.hardware.usb.UsbDevice device : usbManager.getDeviceList().values()) {
                if (device.getVendorId() == AoaProtocol.GOOGLE_VID
                        && (device.getProductId() == AoaProtocol.ACCESSORY_PID
                        || device.getProductId() == AoaProtocol.ACCESSORY_PID_WITH_AUDIO)) {
                    return device;
                }
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new HiUsbException(HiUsbErrorCode.USB_ACCESSORY_UNAVAILABLE,
                "accessory did not re-enumerate in time");
    }

    @Override
    public void release() {
        android.hardware.usb.UsbDeviceConnection current = connection;
        connection = null;
        if (current != null) {
            current.close();
        }
        permissionHelper.release();
    }
}
