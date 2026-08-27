/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.tests.unit.util;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.dspace.xoai.util.DdcUtils;
import org.junit.Test;

public class DdcUtilsTest {

    @Test
    public void testDdcNumberShouldBeExtracted() {
        String ddc = " 004 Test ";
        List<String> result = DdcUtils.extractDdcNumbers(ddc);
        assertEquals(List.of("004"), result);
    }

    @Test
    public void testComplicatedDdcInputShouldReturnListWithDdcNumbers() {
        String ddc = "DDC::500 Some Field::530 Subfield::535 Level 3";
        List<String> result = DdcUtils.extractDdcNumbers(ddc);
        assertEquals(List.of("500", "530", "535"), result);
    }

    @Test
    public void testTooShortDdcNumberShouldReturnEmptyList() {
        String ddc = "24";
        List<String> result = DdcUtils.extractDdcNumbers(ddc);
        assertEquals(List.of(), result);
    }

    @Test
    public void testNullInputShoudReturnEmptyList() {
        List<String> result = DdcUtils.extractDdcNumbers(null);
        assertEquals(List.of(), result);
    }
}
