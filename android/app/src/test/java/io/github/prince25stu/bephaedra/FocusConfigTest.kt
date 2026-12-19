package io.github.prince25stu.bephaedra

import org.junit.Assert.assertEquals
import org.junit.Test

/** without a lock every change is allowed at once; during a lock only stricter rules */
class FocusConfigTest {
    private val H = 3600_000L
    private val t0 = 1_800_000_000_000L
    private val on = FocusConfig(enabled = true, apps = setOf("a", "b"), keywords = setOf("reels"), ytShorts = true,
        waUpdates = true, waStatus = true, waChannels = true)
    private val locked = on.copy(lockUntil = t0 + 48 * H)

    @Test fun noLockAllowsEverything() {
        assertEquals("", on.whyNot(FocusConfig(), t0))
        assertEquals("", on.whyNot(on.copy(apps = emptySet(), ytShorts = false, waStatus = false), t0))
    }

    @Test fun expiredLockAllowsEverything() {
        assertEquals("", locked.whyNot(FocusConfig(), t0 + 49 * H))
    }

    @Test fun lockRefusesLooser() {
        assertEquals("Locked: Focus mode cannot be turned off", locked.whyNot(locked.copy(enabled = false), t0))
        assertEquals("Locked: blocked apps cannot be removed", locked.whyNot(locked.copy(apps = setOf("b")), t0))
        assertEquals("Locked: keywords cannot be removed", locked.whyNot(locked.copy(keywords = emptySet()), t0))
        assertEquals("Locked: Shorts blocking cannot be turned off", locked.whyNot(locked.copy(ytShorts = false), t0))
        assertEquals("Locked: WhatsApp Status blocking cannot be turned off", locked.whyNot(locked.copy(waStatus = false), t0))
        assertEquals("Locked: the lock cannot be shortened", locked.whyNot(locked.copy(lockUntil = t0 + H), t0))
        assertEquals("Locked: study words cannot be added", locked.whyNot(locked.copy(ytAllow = setOf("x")), t0))
    }

    @Test fun lockAllowsStricter() {
        assertEquals("", locked.whyNot(locked.copy(apps = setOf("a", "b", "c"), blockNew = true, lockUntil = t0 + 72 * H), t0))
    }

    @Test fun lockAtMost30Days() {
        assertEquals("A lock can last 30 days at most", on.whyNot(on.copy(lockUntil = t0 + 31 * 24 * H), t0))
    }
}
