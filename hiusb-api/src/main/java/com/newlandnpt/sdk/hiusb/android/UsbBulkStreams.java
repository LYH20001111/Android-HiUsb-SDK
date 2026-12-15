package com.newlandnpt.sdk.hiusb.android;

import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class UsbBulkStreams {

    private UsbBulkStreams() {
    }

    static final class InputStreamImpl extends InputStream {

        private final UsbDeviceConnection connection;
        private final UsbEndpoint endpoint;
        private final byte[] single = new byte[1];

        InputStreamImpl(UsbDeviceConnection connection, UsbEndpoint endpoint) {
            this.connection = connection;
            this.endpoint = endpoint;
        }

        @Override
        public int read() throws IOException {
            int read = read(single, 0, 1);
            return read <= 0 ? -1 : (single[0] & 0xFF);
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            byte[] target = buffer;
            if (offset != 0) {
                target = new byte[length];
            }
            int read = connection.bulkTransfer(endpoint, target, length, AoaProtocol.TRANSFER_TIMEOUT_MILLIS);
            if (read < 0) {
                throw new IOException("usb bulk transfer failed");
            }
            if (read == 0) {
                return -1;
            }
            if (offset != 0) {
                System.arraycopy(target, 0, buffer, offset, read);
            }
            return read;
        }

        @Override
        public int available() {
            return 0;
        }
    }

    static final class OutputStreamImpl extends OutputStream {

        private final UsbDeviceConnection connection;
        private final UsbEndpoint endpoint;

        OutputStreamImpl(UsbDeviceConnection connection, UsbEndpoint endpoint) {
            this.connection = connection;
            this.endpoint = endpoint;
        }

        @Override
        public void write(int value) throws IOException {
            write(new byte[]{(byte) value}, 0, 1);
        }

        @Override
        public void write(byte[] buffer, int offset, int length) throws IOException {
            int written = 0;
            while (written < length) {
                int chunk = Math.min(length - written, endpoint.getMaxPacketSize() * 16);
                int result = connection.bulkTransfer(endpoint, buffer, offset + written, chunk,
                        AoaProtocol.TRANSFER_TIMEOUT_MILLIS);
                if (result <= 0) {
                    throw new IOException("usb bulk transfer failed");
                }
                written += result;
            }
        }
    }
}
