package com.newlandnpt.sdk.hiusb.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.newlandnpt.sdk.hiusb.api.HiUsbConfig;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbConnectionListener;
import com.newlandnpt.sdk.hiusb.api.HiUsbConnectionState;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbErrorCode;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbServices;
import com.newlandnpt.sdk.hiusb.host.HiUsbHostCore;
import com.newlandnpt.sdk.hiusb.api.model.HiUsbAppInfo;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbContract;
import com.newlandnpt.sdk.hiusb.serialization.HiUsbModules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

public final class HiUsbClient {

    public interface UsbDeviceListener {

        void onUsbDeviceAttached(UsbDevice device);

        void onUsbDeviceDetached(UsbDevice device);
    }

    private interface UsbDetachHook {

        void onDetached(UsbDevice device);
    }

    private static final String TAG = "HiUsbClient";

    private final Context context;
    private final HiUsbManagerHolder managerHolder;
    private final HiUsbConfig config;
    private final HiUsbContract contract;
    private final Executor callbackExecutor;
    private final List<HiUsbConnectionListener> connectionListeners = new CopyOnWriteArrayList<>();
    private final List<UsbDeviceListener> deviceListeners = new CopyOnWriteArrayList<>();

    private volatile HiUsbHostCore core;
    private volatile boolean released;

    private HiUsbClient(Context context, HiUsbConfig config) {
        this.context = context.getApplicationContext();
        this.config = config == null ? HiUsbConfig.defaults() : config;
        this.contract = HiUsbModules.contract();
        this.managerHolder = new HiUsbManagerHolder(this.context, deviceListeners, new UsbDetachHook() {
            @Override
            public void onDetached(UsbDevice device) {
                handleUsbDetached(device);
            }
        });
        final Handler handler = new Handler(Looper.getMainLooper());
        this.callbackExecutor = new Executor() {
            @Override
            public void execute(Runnable command) {
                handler.post(command);
            }
        };
    }

    public static HiUsbClient create(Context context) {
        return create(context, HiUsbConfig.defaults());
    }

    public static HiUsbClient create(Context context, HiUsbConfig config) {
        if (context == null) {
            throw new HiUsbException(HiUsbErrorCode.RUNTIME_INIT_FAILED, "context == null");
        }
        HiUsbLog.setLogger(new AndroidLogger());
        return new HiUsbClient(context, config);
    }

    public void connect() {
        List<UsbDevice> devices = candidateDevices();
        if (devices.isEmpty()) {
            throw new HiUsbException(HiUsbErrorCode.USB_DEVICE_NOT_FOUND, "no aoa-capable usb device attached");
        }
        if (devices.size() > 1) {
            throw new HiUsbException(HiUsbErrorCode.USB_DEVICE_AMBIGUOUS,
                    "multiple aoa-capable usb devices attached, choose one explicitly");
        }
        connect(devices.get(0));
    }

    public void connect(UsbDevice device) {
        ensureNotReleased();
        if (device == null) {
            throw new HiUsbException(HiUsbErrorCode.USB_DEVICE_NOT_FOUND, "device == null");
        }
        HiUsbHostCore current = core;
        if (current != null) {
            current.release();
        }
        HiUsbHostCore created = HiUsbHostCore.create(contract,
                new AoaHostTransportProvider(context, device), config, callbackExecutor);
        for (HiUsbConnectionListener listener : connectionListeners) {
            created.addConnectionListener(listener);
        }
        core = created;
        created.connect();
    }

    public void disconnect() {
        HiUsbHostCore current = core;
        if (current != null) {
            current.disconnect();
        }
    }

    public boolean isConnected() {
        HiUsbHostCore current = core;
        return current != null && current.isConnected();
    }

    public HiUsbConnectionState getConnectionState() {
        HiUsbHostCore current = core;
        return current == null ? HiUsbConnectionState.DISCONNECTED : current.getConnectionState();
    }

    public String sessionId() {
        HiUsbHostCore current = core;
        return current == null ? null : current.sessionId();
    }

    public <T extends HiUsbServices> T getService(Class<T> serviceType, String appId) {
        ensureNotReleased();
        HiUsbHostCore current = core;
        if (current == null) {
            throw new HiUsbException(HiUsbErrorCode.SESSION_NOT_ESTABLISHED, "client is not connected");
        }
        return current.getService(serviceType, appId);
    }

    public List<HiUsbAppInfo> deviceApps() {
        HiUsbHostCore current = core;
        return current == null ? Collections.<HiUsbAppInfo>emptyList() : current.deviceApps();
    }

    public void addConnectionListener(HiUsbConnectionListener listener) {
        if (listener == null) {
            return;
        }
        connectionListeners.add(listener);
        HiUsbHostCore current = core;
        if (current != null) {
            current.addConnectionListener(listener);
        }
    }

    public void removeConnectionListener(HiUsbConnectionListener listener) {
        connectionListeners.remove(listener);
        HiUsbHostCore current = core;
        if (current != null) {
            current.removeConnectionListener(listener);
        }
    }

    public void addUsbDeviceListener(UsbDeviceListener listener) {
        if (listener != null) {
            deviceListeners.add(listener);
        }
    }

    public void removeUsbDeviceListener(UsbDeviceListener listener) {
        deviceListeners.remove(listener);
    }

    public List<UsbDevice> usbDevices() {
        List<UsbDevice> devices = new ArrayList<>();
        UsbManager usbManager = usbManager();
        if (usbManager != null) {
            devices.addAll(usbManager.getDeviceList().values());
        }
        return devices;
    }

    /**
     * 可能作为 AOA 对端的设备列表，用于连接前的挑选：
     * 1. 已处于 accessory 模式（18d1:2d0x）的设备直接入选，此时对端已完成切换，不存在歧义；
     * 2. 其余设备只在已授权时探测一次 GET_PROTOCOL，不应答的设备（USB 网卡、Hub、U 盘等）被剔除；
     * 3. 未授权设备无法探测，作为不确定项排在最后。
     * 该方法不触发授权弹窗、不阻塞，可在 UI 线程调用。
     */
    public List<UsbDevice> candidateDevices() {
        List<UsbDevice> all = usbDevices();
        List<UsbDevice> accessories = new ArrayList<>();
        for (UsbDevice device : all) {
            if (AoaProbe.isAccessory(device)) {
                accessories.add(device);
            }
        }
        if (!accessories.isEmpty()) {
            return accessories;
        }
        UsbManager usbManager = usbManager();
        List<UsbDevice> capable = new ArrayList<>();
        List<UsbDevice> unknown = new ArrayList<>();
        for (UsbDevice device : all) {
            if (usbManager == null || !usbManager.hasPermission(device)) {
                unknown.add(device);
            } else if (AoaProbe.supportsAccessory(usbManager, device)) {
                capable.add(device);
            }
        }
        capable.addAll(unknown);
        return capable;
    }

    private UsbManager usbManager() {
        return (UsbManager) context.getSystemService(Context.USB_SERVICE);
    }

    public void release() {
        if (released) {
            return;
        }
        released = true;
        HiUsbHostCore current = core;
        core = null;
        if (current != null) {
            current.release();
        }
        managerHolder.release();
    }

    /**
     * accessory 设备被拔出（对端应用被杀、关机、拔线都会触发）时，HOST 侧必须立即终止会话，
     * 否则残留的 session 会让后续请求把数据写进一个没人接收的端点。
     */
    private void handleUsbDetached(UsbDevice device) {
        if (released || !AoaProbe.isAccessory(device)) {
            return;
        }
        HiUsbHostCore current = core;
        if (current != null && current.isConnected()) {
            HiUsbLog.w(TAG, "accessory detached, closing session");
            try {
                current.disconnect();
            } catch (HiUsbException e) {
                HiUsbLog.w(TAG, "failed to close session on detach: " + e.getMessage());
            }
        }
    }

    private void ensureNotReleased() {
        if (released) {
            throw new HiUsbException(HiUsbErrorCode.SESSION_INVALID_STATE, "client has been released");
        }
    }

    private static final class HiUsbManagerHolder {

        private final Context context;
        private final List<UsbDeviceListener> listeners;
        private final UsbDetachHook detachHook;
        private final Handler mainHandler = new Handler(Looper.getMainLooper());
        private BroadcastReceiver receiver;

        HiUsbManagerHolder(Context context, List<UsbDeviceListener> listeners, UsbDetachHook detachHook) {
            this.context = context;
            this.listeners = listeners;
            this.detachHook = detachHook;
            register();
        }

        private void register() {
            receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context receiverContext, Intent intent) {
                    UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                    if (device == null) {
                        return;
                    }
                    if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
                        notifyAttached(device);
                    } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())) {
                        notifyDetached(device);
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
            filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
        }

        private void notifyAttached(final UsbDevice device) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    for (UsbDeviceListener listener : listeners) {
                        listener.onUsbDeviceAttached(device);
                    }
                }
            });
        }

        private void notifyDetached(final UsbDevice device) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    detachHook.onDetached(device);
                    for (UsbDeviceListener listener : listeners) {
                        listener.onUsbDeviceDetached(device);
                    }
                }
            });
        }

        void release() {
            if (receiver != null) {
                try {
                    context.unregisterReceiver(receiver);
                } catch (IllegalArgumentException e) {
                    HiUsbLog.w(TAG, "usb receiver was already unregistered");
                }
                receiver = null;
            }
        }
    }
}
