package com.newlandnpt.sdk.hiusb.serialization;

import com.squareup.moshi.JsonAdapter;
import com.squareup.moshi.JsonDataException;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

public class TolerantEnumAdapterTest {

    private enum Currency {
        CNY,
        USD
    }

    @Test
    public void decodesKnownName() {
        JsonAdapter<Currency> adapter = TolerantEnumAdapter.create(Currency.class);
        assertEquals(Currency.USD, adapter.fromJsonValue("USD"));
    }

    @Test
    public void decodesUnknownNameToNull() {
        JsonAdapter<Currency> adapter = TolerantEnumAdapter.create(Currency.class);
        assertNull(adapter.fromJsonValue("AUD"));
    }

    @Test
    public void stillRejectsWrongJsonType() {
        JsonAdapter<Currency> adapter = TolerantEnumAdapter.create(Currency.class);
        try {
            adapter.fromJsonValue(Boolean.TRUE);
            fail("expected JsonDataException");
        } catch (JsonDataException expected) {
            // 类型错误不是版本差异，必须暴露出来
        }
    }

    @Test
    public void listSkipsUnknownValues() {
        JsonAdapter<List<Currency>> adapter = TolerantEnumAdapter.createList(Currency.class);
        List<Currency> decoded = adapter.fromJsonValue(Arrays.asList("CNY", "AUD", "USD"));
        assertEquals(Arrays.asList(Currency.CNY, Currency.USD), decoded);
    }
}
