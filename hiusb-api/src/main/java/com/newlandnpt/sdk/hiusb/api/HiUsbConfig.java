package com.newlandnpt.sdk.hiusb.api;

public final class HiUsbConfig {

    public static final long DEFAULT_RPC_TIMEOUT_MILLIS = 30_000L;
    public static final long DEFAULT_HANDSHAKE_TIMEOUT_MILLIS = 10_000L;
    public static final long DEFAULT_HEARTBEAT_INTERVAL_MILLIS = 3_000L;
    public static final int DEFAULT_MAX_CONCURRENCY = 4;

    private final long rpcTimeoutMillis;
    private final long handshakeTimeoutMillis;
    private final long heartbeatIntervalMillis;
    private final int maxConcurrency;

    private HiUsbConfig(Builder builder) {
        this.rpcTimeoutMillis = builder.rpcTimeoutMillis;
        this.handshakeTimeoutMillis = builder.handshakeTimeoutMillis;
        this.heartbeatIntervalMillis = builder.heartbeatIntervalMillis;
        this.maxConcurrency = builder.maxConcurrency;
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

    public static final class Builder {

        private long rpcTimeoutMillis = DEFAULT_RPC_TIMEOUT_MILLIS;
        private long handshakeTimeoutMillis = DEFAULT_HANDSHAKE_TIMEOUT_MILLIS;
        private long heartbeatIntervalMillis = DEFAULT_HEARTBEAT_INTERVAL_MILLIS;
        private int maxConcurrency = DEFAULT_MAX_CONCURRENCY;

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

        public HiUsbConfig build() {
            return new HiUsbConfig(this);
        }
    }
}
