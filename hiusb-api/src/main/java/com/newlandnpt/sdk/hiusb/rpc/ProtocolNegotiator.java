package com.newlandnpt.sdk.hiusb.rpc;

import java.util.Map;

/**
 * 协议版本区间协商：只要求两端支持的版本区间有交集，不要求版本号完全相等。
 * <p>
 * 例如本端支持 [2,3]、对端支持 [1,2]，则协商结果为 2；
 * 本端支持 [3,4]、对端支持 [1,2] 时无交集，判定不兼容。
 * <p>
 * 握手必须显式携带区间，缺失即视为握手失败——不从单个版本号做任何推断。
 */
public final class ProtocolNegotiator {

    /** 两端区间没有交集 */
    public static final int INCOMPATIBLE = -1;

    /** 一段连续的协议版本区间（闭区间） */
    public static final class Range {

        public final int min;
        public final int max;

        public Range(int min, int max) {
            if (min <= 0 || max < min) {
                throw new IllegalArgumentException("invalid protocol range [" + min + "," + max + "]");
            }
            this.min = min;
            this.max = max;
        }

        public String describe() {
            return "[" + min + "," + max + "]";
        }
    }

    /**
     * 读取对端在握手中通告的版本区间；字段缺失或非法时返回 {@code null}。
     */
    public static Range readRange(Map<String, Object> payload) {
        if (payload == null) {
            return null;
        }
        Object min = payload.get(Protocol.FIELD_MIN_VERSION);
        Object max = payload.get(Protocol.FIELD_MAX_VERSION);
        if (!(min instanceof Number) || !(max instanceof Number)) {
            return null;
        }
        int lower = ((Number) min).intValue();
        int upper = ((Number) max).intValue();
        if (lower <= 0 || upper < lower) {
            return null;
        }
        return new Range(lower, upper);
    }

    public static int negotiate(Range local, Range remote) {
        if (local == null || remote == null) {
            return INCOMPATIBLE;
        }
        return negotiate(local.min, local.max, remote.min, remote.max);
    }

    /**
     * @return 两端都能理解的最高版本；无交集时返回 {@link #INCOMPATIBLE}
     */
    public static int negotiate(int localMin, int localMax, int remoteMin, int remoteMax) {
        int lower = Math.max(localMin, remoteMin);
        int upper = Math.min(localMax, remoteMax);
        return lower <= upper ? upper : INCOMPATIBLE;
    }

    private ProtocolNegotiator() {
    }
}
