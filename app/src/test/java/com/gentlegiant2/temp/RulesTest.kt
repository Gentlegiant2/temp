package com.gentlegiant2.temp

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private fun message(sender: String, body: String) = Message(listOf(sender), listOf(body), sender)
    private fun rule(vararg words: String, match: Match = Match.ANY, senderOnly: Boolean = false, alert: Alert = Alert()) =
        Rule(words.toList(), match, senderOnly, alert)

    @Test fun wholeWordsOnly() {
        assertTrue(containsPhrase("Call Mom now", "mom"))
        assertTrue(containsPhrase("Mom's here", "Mom"))
        assertFalse(containsPhrase("one moment", "Mom"))
        assertTrue(containsPhrase("moment, then Mom", "Mom"))
        assertTrue(containsPhrase("今天开会了", "开会"))
        assertFalse(containsPhrase("anything", ""))
    }

    @Test fun matchModes() {
        val m = message("Alex", "urgent: the server is down")
        assertTrue(rule("urgent", "lunch").matches(m))
        assertFalse(rule("urgent", "lunch", match = Match.ALL).matches(m))
        assertTrue(rule("urgent", "server", match = Match.ALL).matches(m))
        assertTrue(rule("lunch", match = Match.NONE).matches(m))
        assertFalse(rule("urgent", senderOnly = true).matches(m))
        assertTrue(rule("alex", senderOnly = true).matches(m))
        assertFalse(rule().matches(m))
    }

    @Test fun schedules() {
        val night = Schedule(1, 22 * 60, 7 * 60) // Monday night
        assertTrue(night.active(0, 23 * 60))
        assertTrue(night.active(1, 6 * 60))
        assertFalse(night.active(1, 23 * 60))
        assertFalse(night.active(0, 6 * 60))
        val wrap = Schedule(1 shl 6, 22 * 60, 7 * 60) // Sunday night reaches into Monday
        assertTrue(wrap.active(0, 60))
        assertTrue(Schedule(127, 0, 0).active(3, 600))
        assertFalse(Schedule(127, 540, 1020).active(3, 1020))
    }

    @Test fun firstMatchWinsAndOffScheduleRulesAreSkipped() {
        val never = Alert(schedule = Schedule(0, 0, 0))
        val profile = Profile(
            listOf(rule("Mom", alert = never), rule("Mom", alert = Alert(sound = "a")), rule("Mom")),
            Alert(sound = "other"),
        )
        assertEquals(1, profile.pick(message("Mom", "hi"), 0, 0).first)
        assertEquals("other", profile.pick(message("Dad", "hi"), 0, 0).second.sound)
        assertEquals(null, Profile(other = never.copy(sound = "x")).pick(message("Dad", "hi"), 0, 0).second.sound)
    }

    @Test fun savedProfilesSurviveTheUpdate() {
        val old = profileFrom(JSONObject("""{"sound":"content://x","vibration":[0,100]}"""))
        assertEquals("content://x", old.other.sound)
        assertEquals(2, old.other.vibration!!.size)
        assertTrue(old.rules.isEmpty())
        val full = Profile(
            listOf(rule("a", "b", match = Match.ALL, senderOnly = true, alert = Alert("", longArrayOf(0, 5), 30, true, 5, Schedule(31, 1, 2)))),
            Alert(cooldownSeconds = 60),
        )
        val back = profileFrom(JSONObject(full.toJson().toString()))
        assertEquals(full.toJson().toString(), back.toJson().toString())
        assertEquals(Schedule(31, 1, 2), back.rules[0].alert.schedule)
    }
}
