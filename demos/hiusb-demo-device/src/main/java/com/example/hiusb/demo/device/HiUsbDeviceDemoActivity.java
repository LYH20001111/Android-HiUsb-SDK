package com.example.hiusb.demo.device;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;

import com.newlandnpt.sdk.hiusb.android.HiUsbRuntime;

public class HiUsbDeviceDemoActivity extends Activity {

    private static Context appContext;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private HiUsbRuntime runtime;
    private TextView statusView;

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_device_demo);
        statusView = findViewById(R.id.status);
        appContext = getApplicationContext();

        runtime = HiUsbRuntime.initialize(this);
    }

    static void toast(final String text) {
        final Context context = appContext;
        if (context == null) {
            return;
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refreshTask);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshTask);
        super.onPause();
    }

    private void refresh() {
        StringBuilder builder = new StringBuilder();
        builder.append("程序B（USB 从机 / Accessory 端）\n\n");
        builder.append("Runtime 已启动: ").append(runtime.isStarted()).append('\n');
        builder.append("提供 App:\n");
        builder.append("  - HiUsbDemo_01: HiUsbPaymentService / HiUsbQueryService\n");
        builder.append("  - HiUsbDemo_02: HiUsbQueryService\n");
        builder.append("提供 Service:\n");
        builder.append("  - com.newlandnpt.sdk.hiusb.api.service.HiUsbPaymentService#cardPayment\n");
        builder.append("  - com.newlandnpt.sdk.hiusb.api.service.HiUsbQueryService#query / #slowQuery\n\n");
        String sessionId = runtime.activeSessionId();
        builder.append("当前 Session: ").append(sessionId == null ? "未连接" : sessionId).append('\n');
        builder.append("业务线程池并发: ").append(runtime.config().maxConcurrency()).append('\n');
        builder.append("请求超时(主机侧): ").append(runtime.config().rpcTimeoutMillis()).append("ms\n\n");
        builder.append("说明：Runtime 由 ContentProvider 自动初始化；\n");
        builder.append("程序A 通过 USB 连接本机后，本页 Session 会自动出现。\n");
        builder.append("无需手动调用，instrumentation 之外也无需额外权限申请。");
        statusView.setText(builder.toString());
    }
}

