package com.dynova.testing

import com.dynova.overlay.contentBoundExpandedWindowHeight
import org.junit.Assert.assertEquals
import org.junit.Test

class ContentBoundWindowTests {
    @Test fun windowFollowsPanelWhileRemainingWithinSafetyBounds() {
        assertEquals(104, contentBoundExpandedWindowHeight(396, 100, 36, 4))
        assertEquals(36, contentBoundExpandedWindowHeight(396, 0, 36, 4))
        assertEquals(396, contentBoundExpandedWindowHeight(396, 500, 36, 4))
        assertEquals(396, contentBoundExpandedWindowHeight(396, Int.MAX_VALUE, 36, 4))
    }
}
