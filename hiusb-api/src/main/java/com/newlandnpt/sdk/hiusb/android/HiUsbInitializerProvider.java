package com.newlandnpt.sdk.hiusb.android;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import com.newlandnpt.sdk.hiusb.api.log.HiUsbLog;

public final class HiUsbInitializerProvider extends ContentProvider {

    private static final String TAG = "HiUsbInitializer";

    @Override
    public boolean onCreate() {
        Context context = getContext();
        if (context != null) {
            try {
                HiUsbRuntime.initialize(context);
            } catch (Throwable t) {
                HiUsbLog.e(TAG, "auto initialization failed", t);
            }
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                        String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
