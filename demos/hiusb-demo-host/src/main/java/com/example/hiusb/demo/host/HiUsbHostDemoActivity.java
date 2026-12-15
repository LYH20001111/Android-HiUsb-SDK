package com.example.hiusb.demo.host;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.hardware.usb.UsbDevice;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.newlandnpt.sdk.hiusb.api.listener.HiUsbCallback;
import com.newlandnpt.sdk.hiusb.api.listener.HiUsbConnectionListener;
import com.newlandnpt.sdk.hiusb.api.error.HiUsbException;
import com.newlandnpt.sdk.hiusb.android.HiUsbClient;
import com.newlandnpt.sdk.hiusb.api.constants.Currency;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService;
import com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService;
import com.newlandnpt.sdk.hiusb.api.request.PaymentRequest;
import com.newlandnpt.sdk.hiusb.api.response.PaymentResponse;
import com.newlandnpt.sdk.hiusb.api.request.QueryRequest;
import com.newlandnpt.sdk.hiusb.api.response.QueryResponse;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HiUsbHostDemoActivity extends Activity {

    private HiUsbClient client;
    private TextView statusView;
    private HiUsbPaymentService paymentService;
    private HiUsbQueryService queryService;

    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_host_demo);

        statusView = findViewById(R.id.status);
        client = HiUsbClient.create(this);
        client.addConnectionListener(new HiUsbConnectionListener() {
            @Override
            public void onConnected(String sessionId) {
                log("已连接，sessionId=" + sessionId);
                paymentService = null;
                queryService = null;
            }

            @Override
            public void onDisconnected(int code, String message) {
                log("连接断开 [" + code + "] " + message);
                paymentService = null;
                queryService = null;
            }

            @Override
            public void onError(int code, String message) {
                log("连接错误 [" + code + "] " + message);
            }
        });
        client.addUsbDeviceListener(new HiUsbClient.UsbDeviceListener() {
            @Override
            public void onUsbDeviceAttached(UsbDevice device) {
                log("USB 设备接入: " + device.getDeviceName());
            }

            @Override
            public void onUsbDeviceDetached(UsbDevice device) {
                log("USB 设备移除: " + device.getDeviceName());
            }
        });

        bind(R.id.btn_connect, this::connect);
        bind(R.id.btn_disconnect, this::disconnect);
        bind(R.id.btn_pay, this::pay);
        bind(R.id.btn_query, this::query);
        bind(R.id.btn_slow_query, this::slowQuery);
        bind(R.id.btn_clear, () -> statusView.setText(""));

        log("程序A 已就绪，等待连接程序B");
    }

    @Override
    protected void onDestroy() {
        if (client != null) {
            client.release();
        }
        super.onDestroy();
    }

    private void bind(int id, Runnable action) {
        Button button = findViewById(id);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                action.run();
            }
        });
    }

    private void connect() {
        List<UsbDevice> devices = client.usbDevices();
        if (devices.isEmpty()) {
            toast("未检测到 USB 设备，请先连接两台设备并打开程序B");
            return;
        }
        if (devices.size() == 1) {
            log("检测到 1 个 USB 设备: " + describe(devices.get(0)));
            connectDevice(devices.get(0));
            return;
        }
        log("检测到 " + devices.size() + " 个 USB 设备，请选择对端设备");
        showDeviceChooser(devices);
    }

    private void showDeviceChooser(final List<UsbDevice> devices) {
        final String[] labels = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            labels[i] = describe(devices.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle("选择对端设备（程序B 所在设备）")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        connectDevice(devices.get(which));
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void connectDevice(UsbDevice device) {
        try {
            log("请求连接 " + describe(device));
            client.connect(device);
        } catch (HiUsbException e) {
            log("连接失败 [" + e.code() + "] " + e.getMessage());
        }
    }

    private static String describe(UsbDevice device) {
        String productName = device.getProductName();
        return String.format(Locale.US, "%s  %04x:%04x  %s", device.getDeviceName(),
                device.getVendorId(), device.getProductId(),
                productName == null ? "未知设备" : productName);
    }

    private void disconnect() {
        client.disconnect();
    }

    private void pay() {
        try {
            if (paymentService == null) {
                paymentService = client.getService(HiUsbPaymentService.class);
            }
            PaymentRequest request = new PaymentRequest();
            request.orderId = "ORDER-" + System.currentTimeMillis();
            request.amount = 1999L;
            request.currency = Currency.CNY;
            request.channel = "qr";
            log("调用 cardPayment: " + request.orderId);
            paymentService.cardPayment(request, new HiUsbCallback<PaymentResponse>() {
                @Override
                public void onSuccess(PaymentResponse response) {
                    log("支付成功: tx=" + response.transactionId
                            + ", success=" + response.success
                            + ", message=" + response.message);
                }

                @Override
                public void onError(int code, String message) {
                    log("支付失败 [" + code + "] " + message);
                }
            });
        } catch (HiUsbException e) {
            log("调用失败 [" + e.code() + "] " + e.getMessage());
        }
    }

    private void query() {
        callQuery(0L);
    }

    private void slowQuery() {
        callQuery(3000L);
    }

    private void callQuery(long sleepMillis) {
        try {
            if (queryService == null) {
                queryService = client.getService(HiUsbQueryService.class);
            }
            QueryRequest request = new QueryRequest();
            request.key = "key-" + System.currentTimeMillis();
            request.sleepMillis = sleepMillis;
            log("调用 " + (sleepMillis > 0L ? "slowQuery" : "query") + ": " + request.key);
            HiUsbQueryService service = queryService;
            if (sleepMillis > 0L) {
                service.slowQuery(request, queryCallback(request.key));
            } else {
                service.query(request, queryCallback(request.key));
            }
        } catch (HiUsbException e) {
            log("调用失败 [" + e.code() + "] " + e.getMessage());
        }
    }

    private HiUsbCallback<QueryResponse> queryCallback(final String key) {
        return new HiUsbCallback<QueryResponse>() {
            @Override
            public void onSuccess(QueryResponse response) {
                log("查询成功: " + key + " -> " + response.value
                        + ", 处理线程=" + response.threadName);
            }

            @Override
            public void onError(int code, String message) {
                log("查询失败 [" + code + "] " + message);
            }
        };
    }

    private void log(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                statusView.append("[" + timeFormat.format(new Date()) + "] " + message + "\n");
                int scroll = statusView.getLayout() == null
                        ? 0 : statusView.getLayout().getHeight() - statusView.getHeight();
                if (scroll > 0) {
                    statusView.scrollTo(0, scroll);
                }
            }
        });
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}

