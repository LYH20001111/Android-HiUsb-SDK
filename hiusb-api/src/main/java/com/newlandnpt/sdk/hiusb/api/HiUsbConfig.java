package com.newlandnpt.sdk.hiusb.api;

public final class HiUsbConfig {

    /**
     * HOST 侧对「本地契约指纹与对端上报指纹不一致」的处理策略。
     */
    public enum ApiCheckMode {
        /** 直接抛 {@code API_FINGERPRINT_MISMATCH}，禁止调用该服务 */
        STRICT,
        /** 记录告警后继续允许调用，由编解码层按当前版本字段容错 */
        WARN
    }

    public static final long DEFAULT_RPC_TIMEOUT_MILLIS = 30_000L;
    public static final long DEFAULT_HANDSHAKE_TIMEOUT_MILLIS = 10_000L;
    public static final long DEFAULT_HEARTBEAT_INTERVAL_MILLIS = 3_000L;
    public static final int DEFAULT_MAX_CONCURRENCY = 4;
    public static final ApiCheckMode DEFAULT_API_CHECK_MODE = ApiCheckMode.WARN;

    private final long rpcTimeoutMillis;
    private final long handshakeTimeoutMillis;
    private final long heartbeatIntervalMillis;
    private final int maxConcurrency;
    private final ApiCheckMode apiCheckMode;

    private HiUsbConfig(Builder builder) {
        this.rpcTimeoutMillis = builder.rpcTimeoutMillis;
        this.handshakeTimeoutMillis = builder.handshakeTimeoutMillis;
        this.heartbeatIntervalMillis = builder.heartbeatIntervalMillis;
        this.maxConcurrency = builder.maxConcurrency;
        this.apiCheckMode = builder.apiCheckMode;
    }

    public static HiUsbConfig defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public long rpcTimeoutMillis() {
        return rpcTimeoutMillis;
    }

    public long handshakeTimeoutMillis() {
        return handshakeTimeoutMillis;
    }

    public long heartbeatIntervalMillis() {
        return heartbeatIntervalMillis;
    }

    public int maxConcurrency() {
        return maxConcurrency;
    }

    public ApiCheckMode apiCheckMode() {
        return apiCheckMode;
    }

    public static final class Builder {

        private long rpcTimeoutMillis = DEFAULT_RPC_TIMEOUT_MILLIS;
        private long handshakeTimeoutMillis = DEFAULT_HANDSHAKE_TIMEOUT_MILLIS;
        private long heartbeatIntervalMillis = DEFAULT_HEARTBEAT_INTERVAL_MILLIS;
        private int maxConcurrency = DEFAULT_MAX_CONCURRENCY;
        private ApiCheckMode apiCheckMode = DEFAULT_API_CHECK_MODE;

        public Builder rpcTimeoutMillis(long value) {
            if (value <= 0L) {
                throw new IllegalArgumentException("rpcTimeoutMillis must be > 0");
            }
            this.rpcTimeoutMillis = value;
            return this;
        }

        public Builder handshakeTimeoutMillis(long value) {
            if (value <= 0L) {
                throw new IllegalArgumentException("handshakeTimeoutMillis must be > 0");
            }
            this.handshakeTimeoutMillis = value;
            return this;
        }

        public Builder heartbeatIntervalMillis(long value) {
            if (value <= 0L) {
                throw new IllegalArgumentException("heartbeatIntervalMillis must be > 0");
            }
            this.heartbeatIntervalMillis = value;
            return this;
        }

        public Builder maxConcurrency(int value) {
            if (value <= 0) {
                throw new IllegalArgumentException("maxConcurrency must be > 0");
            }
            this.maxConcurrency = value;
            return this;
        }

        public Builder apiCheckMode(ApiCheckMode value) {
            if (value == null) {
                throw new IllegalArgumentException("apiCheckMode must not be null");
            }
            this.apiCheckMode = value;
            return this;
        }

        public HiUsbConfig build() {
            return new HiUsbConfig(this);
        }
    }
}
