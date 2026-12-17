package com.newlandnpt.sdk.hiusb.rpc;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ProtocolNegotiatorTest {

    @Test
    public void picksHighestCommonVersion() {
        assertEquals(2, ProtocolNegotiator.negotiate(1, 3, 2, 2));
        assertEquals(2, ProtocolNegotiator.negotiate(2, 2, 1, 3));
        assertEquals(3, ProtocolNegotiator.negotiate(1, 3, 1, 4));
    }

    @Test
    public void acceptsIdenticalRanges() {
        assertEquals(2, ProtocolNegotiator.negotiate(2, 2, 2, 2));
    }

    @Test
    public void acceptsPartialOverlap() {
        assertEquals(3, ProtocolNegotiator.negotiate(2, 4, 1, 3));
    }

    @Test
    public void reportsIncompatibleWhenRangesAreDisjoint() {
        assertEquals(ProtocolNegotiator.INCOMPATIBLE, ProtocolNegotiator.negotiate(3, 4, 1, 2));
        assertEquals(ProtocolNegotiator.INCOMPATIBLE, ProtocolNegotiator.negotiate(2, 2, 3, 3));
    }

    @Test
    public void readsRangeFromHandshakePayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(Protocol.FIELD_MIN_VERSION, 2);
        payload.put(Protocol.FIELD_MAX_VERSION, 3);

        ProtocolNegotiator.Range range = ProtocolNegotiator.readRange(payload);

        assertNotNull(range);
        assertEquals(2, range.min);
        assertEquals(3, range.max);
        assertEquals("[2,3]", range.describe());
        assertEquals(2, ProtocolNegotiator.negotiate(Protocol.LOCAL_RANGE, range));
    }

    @Test
    public void returnsNullWhenRangeIsMissingOrInvalid() {
        assertNull(ProtocolNegotiator.readRange(null));
        assertNull(ProtocolNegotiator.readRange(new LinkedHashMap<String, Object>()));

        Map<String, Object> inverted = new LinkedHashMap<>();
        inverted.put(Protocol.FIELD_MIN_VERSION, 3);
        inverted.put(Protocol.FIELD_MAX_VERSION, 2);
        assertNull(ProtocolNegotiator.readRange(inverted));
    }
}
