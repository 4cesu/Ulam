package io.github.x4cesu.ulam.kit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private var now = 0L
    private val lock = AppLock { now }

    private fun leaveFor(seconds: Int): Boolean {
        lock.onLeave()
        now += seconds * 1000L
        lock.onReturn()
        lock.onInUse()
        return lock.unlocked.value
    }

    @Test
    fun `it starts locked and locks again after a minute away`() {
        assertFalse(lock.unlocked.value)
        lock.unlock()
        assertTrue(leaveFor(59))
        assertFalse(leaveFor(60))
    }

    @Test
    fun `the camera gets ten minutes, but only once`() {
        lock.unlock()
        lock.expectReturn()
        assertTrue(leaveFor(599))
        assertFalse(leaveFor(60))
        lock.unlock()
        lock.expectReturn()
        assertFalse(leaveFor(600))
    }
}
