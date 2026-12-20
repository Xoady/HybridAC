package com.hybridac.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UtilTest {

    @Test
    void wrapsAnglesAcrossBoundaries() {
        assertEquals(2.0D, MathUtil.wrapAngleTo180(362.0D), 1.0E-9D);
        assertEquals(-2.0D, MathUtil.wrapAngleTo180(-362.0D), 1.0E-9D);
        assertEquals(2.0D, MathUtil.wrapAngleTo180(-179.0D - 179.0D), 1.0E-9D);
        assertEquals(-2.0D, MathUtil.wrapAngleTo180(179.0D - -179.0D), 1.0E-9D);
    }

    @Test
    void supportsHexColorFormats() {
        assertTrue(ColorUtil.colorize("&#12abEFTest").startsWith("\u00A7x"));
        assertTrue(ColorUtil.colorize("<#12abEF>Test</#12abEF>").startsWith("\u00A7x"));
        assertTrue(ColorUtil.colorize("&x&1&2&a&b&E&FTest").startsWith("\u00A7x"));
    }
}
