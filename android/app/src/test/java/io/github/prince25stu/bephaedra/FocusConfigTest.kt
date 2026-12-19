package io.github.prince25stu.bephaedra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** the cooldown rules: stricter at once, looser later, undo window, lock */
class FocusConfigTest {
    private val H = 3600_000L
    private val t0 = 1_800_000_000_000L
    private val on = FocusConfig(enabled = true, apps = setOf("a", "b"), keywords = setOf("reels"), ytShorts = true)

    @Test fun offChangesAtOnce() {
        val off = on.copy(enabled = false)
        val f = off.plan(off.copy(apps = emptySet(), ytShorts = false), t0)
        assertEquals(emptySet<String>(), f.apps); assertFalse(f.ytShorts); assertTrue(f.pending.isEmpty())
    }

    @Test fun uncheckAppWaits24h() {
        val f = on.plan(on.copy(apps = setOf("b")), t0)
        assertEquals(setOf("a", "b"), f.apps)
        assertEquals(t0 + 24 * H, f.pending["app:a"])
        assertEquals(setOf("a", "b"), f.applyDue(t0 + 24 * H - 1).apps)
        val g = f.applyDue(t0 + 24 * H)
        assertEquals(setOf("b"), g.apps); assertTrue(g.pending.isEmpty())
    }

    @Test fun flagsAndListsWait24h() {
        val f = on.plan(on.copy(ytShorts = false, keywords = emptySet(), enabled = true), t0)
        assertTrue(f.ytShorts); assertEquals(setOf("reels"), f.keywords)
        assertEquals(t0 + 24 * H, f.pending["flag:ytShorts"]); assertEquals(t0 + 24 * H, f.pending["kw:reels"])
        val g = f.applyDue(t0 + 24 * H)
        assertFalse(g.ytShorts); assertTrue(g.keywords.isEmpty())
    }

    @Test fun checkingAgainCancels() {
        val f = on.plan(on.copy(apps = setOf("b"), ytShorts = false), t0)
        val g = f.plan(on, t0 + H)
        assertTrue(g.pending.isEmpty()); assertEquals(setOf("a", "b"), g.apps); assertTrue(g.ytShorts)
    }

    @Test fun repeatedRequestKeepsFirstTime() {
        val f = on.plan(on.copy(apps = setOf("b")), t0)
        val g = f.plan(on.copy(apps = setOf("b")), t0 + 3 * H)
        assertEquals(t0 + 24 * H, g.pending["app:a"])
    }

    @Test fun addIsImmediateAndUndoable() {
        val f = on.plan(on.copy(apps = setOf("a", "b", "c"), ytStudy = true), t0)
        assertTrue("c" in f.apps); assertTrue(f.ytStudy)
        // a mis-tap undone within 2 minutes: at once
        val g = f.plan(on, t0 + 60_000)
        assertFalse("c" in g.apps); assertFalse(g.ytStudy); assertTrue(g.pending.isEmpty())
        // after 2 minutes it waits
        val k = f.plan(on, t0 + 3 * 60_000)
        assertTrue("c" in k.apps); assertEquals(t0 + 3 * 60_000 + 24 * H, k.pending["app:c"])
    }

    @Test fun disablingFocusWaitsThenAppliesEverything() {
        val f = on.plan(on.copy(enabled = false), t0).plan(on.copy(enabled = false, keywords = emptySet()), t0 + H)
        assertTrue(f.enabled)
        val g = f.applyDue(t0 + 24 * H)
        assertFalse(g.enabled); assertTrue(g.keywords.isEmpty()); assertTrue(g.pending.isEmpty())
    }

    @Test fun studyWordsAddLaterRemoveAtOnce() {
        val f = on.plan(on.copy(ytAllow = setOf("xyz")), t0)
        assertTrue(f.ytAllow.isEmpty()); assertEquals(t0 + 24 * H, f.pending["allow:xyz"])
        assertEquals(setOf("xyz"), f.applyDue(t0 + 24 * H).ytAllow)
        assertTrue(f.plan(on, t0 + H).pending.isEmpty())
        val g = on.copy(ytAllow = setOf("w")).let { it.plan(it.copy(ytAllow = emptySet()), t0) }
        assertTrue(g.ytAllow.isEmpty())
    }

    @Test fun lockCancelsPendingAndRefusesLooser() {
        val f = on.plan(on.copy(apps = setOf("b")), t0)
        val g = f.plan(on.copy(apps = setOf("b"), lockUntil = t0 + 48 * H), t0)
        assertTrue(g.pending.isEmpty()); assertEquals(setOf("a", "b"), g.apps)
        assertEquals("Locked: blocked apps cannot be removed", g.whyNot(g.copy(apps = setOf("b")), t0 + H))
        assertEquals("", g.whyNot(g.copy(apps = setOf("a", "b", "c")), t0 + H))
    }

    @Test fun whatsAppSwitchesWait24h() {
        val w = on.copy(waUpdates = true, waStatus = true, waChannels = true)
        val f = w.plan(w.copy(waChannels = false), t0)
        assertTrue(f.waChannels); assertEquals(t0 + 24 * H, f.pending["flag:waChannels"])
        val g = f.applyDue(t0 + 24 * H)
        assertFalse(g.waChannels); assertTrue(g.waUpdates && g.waStatus)
        assertEquals("Locked: WhatsApp Status blocking cannot be turned off",
            w.copy(lockUntil = t0 + H).whyNot(w.copy(lockUntil = t0 + H, waStatus = false), t0))
    }

    private val lk = on.copy(waUpdates = true, waStatus = true, waChannels = true, lockUntil = t0 + 48 * H)

    @Test fun lockRefusesLooser() {
        assertEquals("Locked: Focus mode cannot be turned off", lk.whyNot(lk.copy(enabled = false), t0))
        assertEquals("Locked: blocked apps cannot be removed", lk.whyNot(lk.copy(apps = setOf("b")), t0))
        assertEquals("Locked: keywords cannot be removed", lk.whyNot(lk.copy(keywords = emptySet()), t0))
        assertEquals("Locked: Shorts blocking cannot be turned off", lk.whyNot(lk.copy(ytShorts = false), t0))
        assertEquals("Locked: WhatsApp Status blocking cannot be turned off", lk.whyNot(lk.copy(waStatus = false), t0))
        assertEquals("Locked: the lock cannot be shortened", lk.whyNot(lk.copy(lockUntil = t0 + H), t0))
        assertEquals("Locked: study words cannot be added", lk.whyNot(lk.copy(ytAllow = setOf("x")), t0))
    }
    @Test fun lockAllowsStricter() {
        assertEquals("", lk.whyNot(lk.copy(apps = setOf("a", "b", "c"), blockNew = true, lockUntil = t0 + 72 * H), t0))
    }
    @Test fun lockAtMost180Days() {
        assertEquals("A lock can last 180 days at most", on.whyNot(on.copy(lockUntil = t0 + 181 * 24 * H), t0))
    }
}
