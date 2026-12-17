package com.newlandnpt.sdk.hiusb.android;

final class AoaProtocol {

    static final int REQUEST_GET_PROTOCOL = 51;
    static final int REQUEST_SEND_STRING = 52;
    static final int REQUEST_START = 53;

    static final int STRING_MANUFACTURER = 0;
    static final int STRING_MODEL = 1;
    static final int STRING_DESCRIPTION = 2;
    static final int STRING_VERSION = 3;
    static final int STRING_URI = 4;
    static final int STRING_SERIAL = 5;

    static final int TYPE_VENDOR = 0x40;
    static final int TYPE_RECIPIENT_DEVICE = 0x00;
    static final int DIRECTION_OUT = TYPE_VENDOR | TYPE_RECIPIENT_DEVICE;
    static final int DIRECTION_IN = 0xC0 | TYPE_RECIPIENT_DEVICE;

    static final String MANUFACTURER = "Newland";
    static final String MODEL = "HiUsb";
    static final String DESCRIPTION = "HiUsb SDK Accessory";
    static final String VERSION = "2.3.0";
    static final String URI = "com.newlandnpt.sdk.hiusb";
    static final String SERIAL = "hiusb-2.3.0";

    static final int GOOGLE_VID = 0x18D1;
    static final int ACCESSORY_PID = 0x2D00;
    static final int ACCESSORY_PID_WITH_AUDIO = 0x2D01;

    static final long ACCESSORY_ATTACH_TIMEOUT_MILLIS = 15_000L;

    /** 探测 GET_PROTOCOL 的超时：非 AOA 设备会直接 STALL，正常对端会立即应答。 */
    static final int PROBE_TIMEOUT_MILLIS = 1_000;

    /** 读超时只用于轮询：超时表示"暂无数据"，由读线程继续下一次读，不会中断会话。 */
    static final int BULK_READ_TIMEOUT_MILLIS = 200;

    /** 写超时必须有限：对端消失时 bulkTransfer 会一直 NAK，超时后按发送失败处理，避免阻塞调用线程。 */
    static final int BULK_WRITE_TIMEOUT_MILLIS = 1_000;

    private AoaProtocol() {
    }
}
