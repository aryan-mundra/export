package com.bnpp.export.service.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GroupCsvTest {

    @Test
    void valuesAreQuotedOnlyWhenNeeded() {
        assertEquals("plain", GroupCsv.quote("plain"));
        assertEquals("\"a,b\"", GroupCsv.quote("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", GroupCsv.quote("say \"hi\""));
        assertEquals("\"two\nlines\"", GroupCsv.quote("two\nlines"));
        assertEquals("", GroupCsv.quote(""));
    }
}
