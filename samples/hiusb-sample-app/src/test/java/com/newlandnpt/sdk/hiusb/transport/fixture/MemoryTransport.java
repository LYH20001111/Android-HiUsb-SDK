package com.newlandnpt.sdk.hiusb.transport.fixture;

import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.transport.HiUsbFrames;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;
import com.newlandnpt.sdk.hiusb.transport.TransportException;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MemoryTransport implements HiUsbTransport {

    private static final Object CLOSE_SIGNAL = new Object();

    private MemoryTransport peer;
    private final LinkedBlockingQueue<Object> queue = new LinkedBlockingQueue<>();
    private final AtomicBoolean open = new AtomicBoolean(true);
    private final AtomicBoolean closedNotified = new AtomicBoolean(false);
    private volatile Listener listener;
    private Thread worker;

    public static MemoryTransport[] pair() {
        MemoryTransport a = new MemoryTransport();
        MemoryTransport b = new MemoryTransport();
        a.peer = b;
        b.peer = a;
        return new MemoryTransport[]{a, b};
    }

    @Override
    public void start(Listener newListener) {
        listener = newListener;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                dispatchLoop();
            }
        }, "hiusb-memory-transport");
        worker.setDaemon(true);
        worker.start();
    }

    private void dispatchLoop() {
        try {
            while (true) {
                Object item = queue.take();
                if (item == CLOSE_SIGNAL) {
                    return;
                }
                Listener target = listener;
                if (target != null) {
                    target.onFrame((byte[]) item);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void send(byte[] payload) {
        if (!open.get() || !peer.open.get()) {
            throw new TransportException(HiUsbErrorCode.USB_DISCONNECTED, "transport is closed");
        }
        byte[] frame = HiUsbFrames.encode(payload);
        int payloadLength = HiUsbFrames.readLength(frame, 0);
        byte[] body = new byte[payloadLength];
        System.arraycopy(frame, HiUsbFrames.HEADER_SIZE, body, 0, payloadLength);
        peer.queue.add(body);
    }

    @Override
    public void close() {
        boolean wasOpen = open.getAndSet(false);
        queue.add(CLOSE_SIGNAL);
        if (wasOpen && closedNotified.compareAndSet(false, true)) {
            Listener target = listener;
            if (target != null) {
                target.onClosed(HiUsbErrorCode.USB_DISCONNECTED, "transport closed locally", null);
            }
        }
        if (peer.open.get()) {
            peer.closeFromRemote();
        }
    }

    private void closeFromRemote() {
        boolean wasOpen = open.getAndSet(false);
        queue.add(CLOSE_SIGNAL);
        if (wasOpen && closedNotified.compareAndSet(false, true)) {
            Listener target = listener;
            if (target != null) {
                target.onClosed(HiUsbErrorCode.USB_DISCONNECTED, "transport closed by peer", null);
            }
        }
    }

    @Override
    public boolean isOpen() {
        return open.get();
    }

    @Override
    public String description() {
        return "memory-transport";
    }
}
