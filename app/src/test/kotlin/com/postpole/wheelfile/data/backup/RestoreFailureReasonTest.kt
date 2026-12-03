package com.postpole.wheelfile.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestoreFailureReasonTest {
    @Test
    fun failureReason_mapsEveryOutcome() {
        assertNull(RestoreOutcome.Restored(vehicles = 1, archivedForCap = 0).failureReason())
        assertEquals("invalid", RestoreOutcome.Invalid.failureReason())
        assertEquals("newer", RestoreOutcome.Newer.failureReason())
        assertEquals("too_large", RestoreOutcome.TooLarge.failureReason())
        assertEquals("no_space", RestoreOutcome.NoSpace.failureReason())
    }
}
