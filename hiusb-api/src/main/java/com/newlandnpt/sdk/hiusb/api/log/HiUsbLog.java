package com.newlandnpt.sdk.hiusb.api.log;

public final class HiUsbLog {

    private static volatile HiUsbLogger logger = new HiUsbLogger() {
        @Override
        public void d(String tag, String message) {
        }

        @Override
        public void i(String tag, String message) {
        }

        @Override
        public void w(String tag, String message) {
        }

        @Override
        public void e(String tag, String message, Throwable throwable) {
        }
    };

    private HiUsbLog() {
    }

    public static void setLogger(HiUsbLogger newLogger) {
        logger = newLogger == null
                ? new HiUsbLogger() {
            @Override
            public void d(String tag, String message) {
            }

            @Override
            public void i(String tag, String message) {
            }

            @Override
            public void w(String tag, String message) {
            }

            @Override
            public void e(String tag, String message, Throwable throwable) {
            }
        }
                : newLogger;
    }

    public static HiUsbLogger logger() {
        return logger;
    }

    public static void d(String tag, String message) {
        logger.d(tag, message);
    }

    public static void i(String tag, String message) {
        logger.i(tag, message);
    }

    public static void w(String tag, String message) {
        logger.w(tag, message);
    }

    public static void e(String tag, String message, Throwable throwable) {
        logger.e(tag, message, throwable);
    }
}
