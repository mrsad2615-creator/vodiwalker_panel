package com.hadaf.app.domain

import org.junit.Assert.*
import org.junit.Test

class MetricsTest {
    @Test fun accuracyRejectsInvalidSamples() {
        assertNull(Metrics.accuracy(0, 0)); assertNull(Metrics.accuracy(4, 3))
        assertEquals(75.0, Metrics.accuracy(3, 4)!!, 0.00001)
    }
    @Test fun typingSpeedRequiresTimeAndText() {
        assertNull(Metrics.typingWpm("", 2000)); assertNull(Metrics.typingWpm("hello", 0))
        assertEquals(60.0, Metrics.typingWpm("hello", 1000)!!, 0.00001)
        assertEquals(12.0, Metrics.typingWpm("😀", 1000)!!, 0.00001)
    }
    @Test fun unicodeNormalizationPreservesMeaningfulJoiner() {
        assertEquals(0, Metrics.editDistance("کی", "كي"))
        assertEquals(1, Metrics.editDistance("می‌رویم", "میرویم"))
        assertEquals(0, Metrics.editDistance("é", "e\u0301"))
        assertEquals(1, Metrics.editDistance("😀", ""))
    }
}
