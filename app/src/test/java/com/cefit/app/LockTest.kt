package com.cefit.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    private var now = 0L
    private val lock = Lock { now }

    @Test fun itAsksAgainOnlyAfterAWhileAway() {
        assertFalse("closed at the start", lock.open.value)
        lock.back(); assertFalse(lock.open.value)
        lock.opened(); lock.left(); now += 59_000; lock.back()
        assertTrue("a photo of a plate", lock.open.value)
        now += 600_000; lock.back()
        assertTrue("it never left", lock.open.value)
        lock.left(); now += 60_000; lock.back()
        assertFalse(lock.open.value)
    }
}
