package com.gentlegiant2.temp

import org.json.JSONArray
import org.json.JSONObject

enum class Match { ANY, ALL, NONE }

/** days: bit 0 is Monday. from and to: minutes after midnight. Equal times mean the whole day. */
data class Schedule(val days: Int, val from: Int, val to: Int) {
    fun on(day: Int) = days and (1 shl day) != 0

    fun active(day: Int, minute: Int): Boolean = when {
        from == to -> on(day)
        from < to -> on(day) && minute >= from && minute < to
        // Past midnight, the early hours belong to the day before.
        else -> (on(day) && minute >= from) || (on((day + 6) % 7) && minute < to)
    }
}

/** sound: null = the app's own, "" = silent, otherwise a URI. vibration: null = the app's own. */
data class Alert(
    val sound: String? = null,
    val vibration: LongArray? = null,
    val cooldownSeconds: Int = 0,
    val breakThrough: Boolean = false,
    val remindMinutes: Int = 0,
    val schedule: Schedule? = null,
)

/** What a notification says, split into who it is from and everything else. */
class Message(val senders: List<String>, val body: List<String>, val conversation: String)

data class Rule(val words: List<String>, val match: Match, val senderOnly: Boolean, val alert: Alert) {
    fun matches(message: Message): Boolean {
        if (words.isEmpty()) return false
        val places = if (senderOnly) message.senders else message.senders + message.body
        val found = { word: String -> places.any { containsPhrase(it, word) } }
        return when (match) {
            Match.ANY -> words.any(found)
            Match.ALL -> words.all(found)
            Match.NONE -> words.none(found)
        }
    }
}

/** An app's alerts: rules checked in order, then everything else. */
data class Profile(val rules: List<Rule> = emptyList(), val other: Alert = Alert()) {
    /** The rule's position (-1 for everything else) and what it asks for. */
    fun pick(message: Message, day: Int, minute: Int): Pair<Int, Alert> {
        val on = { a: Alert -> a.schedule?.active(day, minute) ?: true }
        rules.forEachIndexed { i, rule ->
            if (on(rule.alert) && rule.matches(message)) return i to rule.alert
        }
        return -1 to (if (on(other)) other else Alert())
    }
}

/** Whole words only, so that "Mom" does not match "moment". */
fun containsPhrase(text: String, phrase: String): Boolean {
    if (phrase.isEmpty()) return false
    var from = 0
    while (true) {
        val i = text.indexOf(phrase, from, ignoreCase = true)
        if (i < 0) return false
        val end = i + phrase.length
        if ((i == 0 || !joined(text[i - 1], phrase.first())) &&
            (end == text.length || !joined(phrase.last(), text[end]))) return true
        from = i + 1
    }
}

private fun joined(a: Char, b: Char) =
    a.isLetterOrDigit() && b.isLetterOrDigit() && !unspaced(a) && !unspaced(b)

/** Scripts written without spaces between words. */
private fun unspaced(c: Char) = when (Character.UnicodeScript.of(c.code)) {
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA, Character.UnicodeScript.THAI -> true
    else -> false
}

fun Alert.toJson(o: JSONObject = JSONObject()): JSONObject {
    sound?.let { o.put("sound", it) }
    vibration?.let { v -> o.put("vibration", JSONArray().apply { v.forEach { put(it) } }) }
    if (cooldownSeconds > 0) o.put("cooldown", cooldownSeconds)
    if (breakThrough) o.put("breakThrough", true)
    if (remindMinutes > 0) o.put("remind", remindMinutes)
    schedule?.let { o.put("schedule", JSONObject().put("days", it.days).put("from", it.from).put("to", it.to)) }
    return o
}

fun alertFrom(o: JSONObject): Alert {
    val v = o.optJSONArray("vibration")
    return Alert(
        if (o.has("sound")) o.getString("sound") else null,
        v?.let { a -> LongArray(a.length()) { a.getLong(it) } },
        o.optInt("cooldown"),
        o.optBoolean("breakThrough"),
        o.optInt("remind"),
        o.optJSONObject("schedule")?.let { Schedule(it.getInt("days"), it.getInt("from"), it.getInt("to")) },
    )
}

fun Rule.toJson(): JSONObject = alert.toJson(
    JSONObject().put("words", JSONArray(words)).put("match", match.name).put("senderOnly", senderOnly))

fun ruleFrom(o: JSONObject): Rule {
    val words = o.optJSONArray("words") ?: JSONArray()
    return Rule(
        List(words.length()) { words.getString(it) },
        Match.valueOf(o.optString("match", Match.ANY.name)),
        o.optBoolean("senderOnly"),
        alertFrom(o),
    )
}

/** The "everything else" alert sits at the top level, which is how versions before rules saved it. */
fun Profile.toJson(): JSONObject =
    other.toJson().put("rules", JSONArray().apply { rules.forEach { put(it.toJson()) } })

fun profileFrom(o: JSONObject): Profile {
    val rules = o.optJSONArray("rules") ?: JSONArray()
    return Profile(List(rules.length()) { ruleFrom(rules.getJSONObject(it)) }, alertFrom(o))
}
