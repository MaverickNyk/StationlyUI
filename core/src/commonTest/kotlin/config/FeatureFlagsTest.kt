package config

import com.stationly.core.config.FeatureFlags
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Flags on for some accounts before everyone (backend FEATURE_FLAGS.md, "Some
 * people first", 2026-12-25): what the app keeps, and what it never keeps.
 */
class FeatureFlagsTest {

    private val me = "Uabc123DEF456"
    private val other = "Zzz999yyy888"
    private val t0 = 1_000_000L

    @AfterTest fun tearDown() = FeatureFlags.resetForTest()

    private fun answer(vararg on: String, forUid: String? = null, userOnly: List<String> = emptyList()): Map<String, String> {
        val m = mutableMapOf(
            "flag.nationalRail.enabled" to "false",
            "flag.nationalRail.mode" to "false",
            "flag.dream.designer" to "false",
        )
        on.forEach { m["flag.$it"] = "true" }
        if (forUid != null) {
            m["flag._for"] = forUid
            m["flag._user"] = userOnly.joinToString(",")
        }
        return m
    }

    @Test fun anAnswerIsTakenAsItIsWhenNobodyIsKnown() {
        FeatureFlags.refresh(answer("nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        assertTrue(FeatureFlags.isOn("nationalRail.mode"))
        assertFalse(FeatureFlags.isOn("_for"), "a marker is never a flag")
        assertFalse(FeatureFlags.isOn("_user"))
    }

    @Test fun aSignedInAccountKeepsItsOwnFlagsThroughAnAnswerForNobody() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.enabled", "nationalRail.mode", forUid = me,
            userOnly = listOf("nationalRail.enabled", "nationalRail.mode")), t0)
        FeatureFlags.refresh(answer(), t0 + 60_000)
        assertTrue(FeatureFlags.isOn("nationalRail.enabled"), "its token missed one fetch: no flicker")
        assertTrue(FeatureFlags.isOn("nationalRail.mode"))
    }

    @Test fun everyonesValuesStillApplyAtOnce() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("dream.designer", "nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        // dream.designer was everyone's, and everyone's is now off: the kill switch wins.
        FeatureFlags.refresh(answer(), t0 + 60_000)
        assertFalse(FeatureFlags.isOn("dream.designer"))
        assertTrue(FeatureFlags.isOn("nationalRail.mode"))
    }

    @Test fun theKillSwitchIsNeverKept() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.enabled", "nationalRail.mode", forUid = me,
            userOnly = listOf("nationalRail.enabled", "nationalRail.mode")), t0)
        // The server side switched off, in an answer for nobody: off at once,
        // for this account too. Only that flag: the other is still kept.
        FeatureFlags.refresh(answer() + ("flag._off" to "nationalRail.enabled"), t0 + 60_000)
        assertFalse(FeatureFlags.isOn("nationalRail.enabled"))
        assertTrue(FeatureFlags.isOn("nationalRail.mode"))
        assertFalse(FeatureFlags.isOn("_off"), "a marker is never a flag")
    }

    @Test fun nothingIsKeptThroughAnAnswerWithNoFlagsAtAll() {
        // PR #126 review: a backend rolled back to before flags sends none, and
        // the account's own flags were kept on for up to a day.
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        FeatureFlags.refresh(mapOf("home.title" to "Stationly"), t0 + 60_000)
        assertFalse(FeatureFlags.isOn("nationalRail.mode"))
    }

    @Test fun keptForADayAtMost() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        FeatureFlags.refresh(answer(), t0 + FeatureFlags.CARRY_MS)
        assertFalse(FeatureFlags.isOn("nationalRail.mode"))
    }

    @Test fun anotherAccountsAnswerLosesThatAccountsOwnFlags() {
        FeatureFlags.signedInUid = { other }
        FeatureFlags.refresh(answer("dream.designer", "nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        assertFalse(FeatureFlags.isOn("nationalRail.mode"), "cached for someone else")
        assertTrue(FeatureFlags.isOn("dream.designer"), "everyone's stays")
    }

    @Test fun nothingIsCarriedToAnotherAccount() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        FeatureFlags.signedInUid = { other }
        FeatureFlags.refresh(answer(), t0 + 1_000)
        assertFalse(FeatureFlags.isOn("nationalRail.mode"))
    }

    @Test fun aFreshAnswerForTheAccountReplacesWhatWasKept() {
        FeatureFlags.signedInUid = { me }
        FeatureFlags.refresh(answer("nationalRail.mode", forUid = me, userOnly = listOf("nationalRail.mode")), t0)
        // Taken off the list: the next answer for this account says so.
        FeatureFlags.refresh(answer(forUid = me), t0 + 1_000)
        FeatureFlags.refresh(answer(), t0 + 2_000)
        assertFalse(FeatureFlags.isOn("nationalRail.mode"))
        assertEquals(emptySet(), FeatureFlags.on.value)
    }
}
