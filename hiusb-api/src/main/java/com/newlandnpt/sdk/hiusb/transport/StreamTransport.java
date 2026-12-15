package com.newlandnpt.sdk.hiusb.transport;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;

public final class StreamTransport implements HiUsbTransport {

    private static final String TAG = "HiUsbTransport";

    private final InputStream input;
    private final OutputStream output;
    private final String description;
    private final java.io.Closeable resource;
    private final Object writeLock = new Object();
    private final AtomicBoolean open = new AtomicBoolean(true);
    private final AtomicBoolean closedNotified = new AtomicBoolean(false);
    private final FrameReader frameReader = new FrameReader();

    private volatile Listener listener;
    private Thread readerThread;

    public StreamTransport(InputStream input, OutputStream output, String description) {
        this(input, output, description, null);
    }

    public StreamTransport(InputStream input, OutputStream output, String description,
                           java.io.Closeable resource) {
        this.input = input;
        this.output = output;
        this.description = description;
        this.resource = resource;
    }

    @Override
    public void start(final Listener newListener) {
        if (newListener == null) {
            throw new IllegalArgumentException("listener == null");
        }
        if (listener != null) {
            throw new IllegalStateException("transport already started");
        }
        listener = newListener;
        readerThread = new Thread(new Runnable() {
            @Override
            public void run() {
                readLoop();
            }
        }, "hiusb-transport-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private void readLoop() {
        byte[] chunk = new byte[8192];
        int code = HiUsbErrorCode.USB_DISCONNECTED;
        String message = "transport closed";
        Throwable cause = null;
        try {
            while (open.get()) {
                int read = input.read(chunk);
                if (read < 0) {
                    break;
                }
                if (read == 0) {
                    // 轮询超时，本次无数据
                    continue;
                }
                frameReader.push(chunk, 0, read, new HiUsbFrameSink() {
                    @Override
                    public void onFrame(byte[] payload) {
                        Listener target = listener;
                        if (target != null && open.get()) {
                            target.onFrame(payload);
                        }
                    }
                });
            }
        } catch (TransportException e) {
            code = e.code();
            message = e.getMessage();
            cause = e;
            HiUsbLog.e(TAG, "protocol error: " + message, e);
        } catch (IOException e) {
            code = HiUsbErrorCode.USB_IO_ERROR;
            message = String.valueOf(e.getMessage());
            cause = e;
            HiUsbLog.w(TAG, "read failed: " + message);
        } catch (RuntimeException e) {
            code = HiUsbErrorCode.RPC_INTERNAL_ERROR;
            message = String.valueOf(e.getMessage());
            cause = e;
            HiUsbLog.e(TAG, "unexpected read failure", e);
        } finally {
            closeInternal(code, message, cause, true);
        }
    }

    @Override
    public void send(byte[] payload) {
        if (!open.get()) {
            throw new TransportException(HiUsbErrorCode.USB_DISCONNECTED, "transport is closed");
        }
        byte[] frame = HiUsbFrames.encode(payload);
        synchronized (writeLock) {
            try {
                output.write(frame);
                output.flush();
            } catch (IOException e) {
                TransportException failure = new TransportException(HiUsbErrorCode.USB_TRANSFER_FAILED,
                        String.valueOf(e.getMessage()), e);
                closeInternal(HiUsbErrorCode.USB_TRANSFER_FAILED, failure.getMessage(), e, true);
                throw failure;
            }
        }
    }

    @Override
    public void close() {
        closeInternal(HiUsbErrorCode.USB_DISCONNECTED, "transport closed locally", null, true);
    }

    private void closeInternal(int code, String message, Throwable cause, boolean notify) {
        boolean wasOpen = open.getAndSet(false);
        closeQuietly(input);
        closeQuietly(output);
        closeQuietly(resource);
        if (notify && closedNotified.compareAndSet(false, true)) {
            Listener target = listener;
            if (target != null && wasOpen) {
                target.onClosed(code, message, cause);
            }
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }

    @Override
    public boolean isOpen() {
        return open.get();
    }

    @Override
    public String description() {
        return description;
    }
}
