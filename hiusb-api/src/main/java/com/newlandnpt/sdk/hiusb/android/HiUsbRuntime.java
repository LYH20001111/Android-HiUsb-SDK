package com.newlandnpt.sdk.hiusb.android;

import android.content.Context;
import android.hardware.usb.UsbAccessory;
import android.hardware.usb.UsbManager;

import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;
import com.newlandnpt.sdk.hiusb.device.HiUsbDeviceRuntime;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModules;
import com.newlandnpt.sdk.hiusb.transport.HiUsbTransport;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public final class HiUsbRuntime {

    private static final String TAG = "HiUsbRuntime";

    private static final long POLL_INTERVAL_MILLIS = 500L;

    private static final Object LOCK = new Object();

    private static volatile HiUsbRuntime instance;

    private final Context context;
    private final HiUsbConfig config;
    private final ScheduledExecutorService scheduler;

    private volatile HiUsbDeviceRuntime deviceRuntime;
    private volatile HiUsbTransport attachedTransport;
    private volatile UsbAccessory currentAccessory;
    private volatile boolean started;

    private HiUsbRuntime(Context context, HiUsbConfig config) {
        this.context = context.getApplicationContext();
        this.config = config == null ? HiUsbConfig.defaults() : config;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "hiusb-accessory-monitor");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    public static HiUsbRuntime initialize(Context context) {
        return initialize(context, HiUsbConfig.defaults());
    }

    public static HiUsbRuntime initialize(Context context, HiUsbConfig config) {
        if (context == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED, "context == null");
        }
        synchronized (LOCK) {
            if (instance != null && instance.started) {
                return instance;
            }
            HiUsbLog.setLogger(new AndroidLogger());
            HiUsbRuntime runtime = new HiUsbRuntime(context, config);
            runtime.start();
            instance = runtime;
            return runtime;
        }
    }

    public static HiUsbRuntime getInstance() {
        return instance;
    }

    public static void shutdown() {
        synchronized (LOCK) {
            HiUsbRuntime runtime = instance;
            instance = null;
            if (runtime != null) {
                runtime.stop();
            }
        }
    }

    private void start() {
        try {
            deviceRuntime = HiUsbDeviceRuntime.create(HiUsbModules.contract(),
                    HiUsbModules.appRegistry(), config);
            deviceRuntime.start();
            started = true;
            scheduler.scheduleWithFixedDelay(new Runnable() {
                @Override
                public void run() {
                    pollAccessory();
                }
            }, 0L, POLL_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
            HiUsbLog.i(TAG, "device runtime started");
        } catch (RuntimeException e) {
            started = false;
            HiUsbLog.e(TAG, "failed to start device runtime", e);
        }
    }

    private void stop() {
        started = false;
        scheduler.shutdownNow();
        HiUsbDeviceRuntime runtime = deviceRuntime;
        deviceRuntime = null;
        if (runtime != null) {
            runtime.stop();
        }
        HiUsbTransport transport = attachedTransport;
        attachedTransport = null;
        if (transport != null) {
            transport.close();
        }
        currentAccessory = null;
    }

    private void pollAccessory() {
        if (!started) {
            return;
        }
        UsbManager usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
        if (usbManager == null) {
            return;
        }
        UsbAccessory accessory = null;
        UsbAccessory[] accessories = usbManager.getAccessoryList();
        if (accessories != null && accessories.length > 0) {
            accessory = accessories[0];
        }
        if (accessory == null) {
            currentAccessory = null;
            closeAttachedTransport();
            return;
        }
        if (accessory.equals(currentAccessory)) {
            return;
        }
        currentAccessory = accessory;
        closeAttachedTransport();
        try {
            HiUsbTransport transport = AoaAccessoryTransport.open(context, accessory);
            attachedTransport = transport;
            deviceRuntime.attach(transport);
            HiUsbLog.i(TAG, "accessory attached, session started");
        } catch (HiUsbException e) {
            HiUsbLog.e(TAG, "failed to open accessory", e);
        }
    }

    private void closeAttachedTransport() {
        HiUsbTransport transport = attachedTransport;
        attachedTransport = null;
        if (transport != null) {
            transport.close();
        }
    }

    public boolean isStarted() {
        return started;
    }

    public String activeSessionId() {
        HiUsbDeviceRuntime runtime = deviceRuntime;
        return runtime == null ? null : runtime.activeSessionId();
    }

    public HiUsbConfig config() {
        return config;
    }
}
