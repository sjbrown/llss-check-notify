package io.github.sjbrown.lineupwatch.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** All data here is invented. */
class CalendarTest {
    private val standby = """{"id":"1001","start":"2026-12-27T15:30:00.000Z","end":"2026-12-27T16:30:00.000Z",
        "label":"Stand-by Pay","activitysession":null,"worklocation":{"id":"7"}}"""
    private val ana = guest("Ana", "Beginner")
    private val ben = guest("Ben", "Novice")
    private val dayOff = """{"id":"31","start":"2026-12-27T07:00:00.000Z","end":"2026-12-28T06:59:59.999Z","type":{"id":"85"}}"""

    private fun guest(name: String, level: String, birthday: String = "2015-01-01", type: String = "160") =
        """{"person":{"firstname":"$name","lastname":"Example","birthday":"$birthday","activityprofiles":[
            {"activitytype":{"id":"$type","name":"Adult Group - Ski"},"fieldValues":[{"fieldName":"Ski","listValue":["$level"]}]}]}}"""

    private fun lesson(
        vararg guests: String = arrayOf(ana, ben), end: String = "21:30", level: String = "Beginner",
        commissions: String = "", name: String = "Adult Group Ski",
    ) = """{"id":"1002","start":"2026-12-27T16:30:00.000Z","end":"2026-12-27T$end:00.000Z","label":null,
        "worklocation":{"id":"7"},"activitysession":{"participants":[${guests.joinToString(",")}],"group":{"id":"2001",
        "variant":{"name":"$name"},"fieldValues":[{"fieldName":"Ski","stringValue":"$level"}],
        "commissions":[$commissions],"activity":{"id":"897","type":{"id":"160"}},"worklocation":{"id":"7"}}}}"""

    private fun body(shifts: List<String>, availability: List<String> = listOf()) =
        """{"data":{"availabilitiesOfEmployee":[${availability.joinToString(",")}],"shiftsOfEmployee":[${shifts.joinToString(",")}]}}"""

    private fun read(body: String, status: Int = 200) = readCalendar(status, body, LocalDate.of(2026, 12, 27), "55")

    private fun calendar(vararg shifts: String, availability: List<String> = listOf()) =
        (read(body(shifts.toList(), availability)) as Answer.Valid).value

    private fun change(before: Calendar, after: Calendar) = after.changesSince(before)

    @Test
    fun `reads a lesson`() {
        val shift = calendar(lesson()).shifts.single()
        assertEquals("Adult Group Ski", shift.title)
        assertEquals(listOf("Ana Example", "Ben Example"), shift.lesson!!.guests.map { it.name })
        assertEquals(listOf("Ski: Beginner"), shift.lesson.guests[0].levels)
    }

    @Test
    fun `order, birthdays and other sports don't count as a change`() {
        val before = calendar(standby, lesson())
        assertEquals(before, calendar(lesson(ben, ana), standby))
        assertEquals(before, calendar(standby, lesson(guest("Ana", "Beginner", birthday = "2015-02-02"), ben)))
        assertEquals(calendar(lesson(guest("Ana", "Expert", type = "9"))), calendar(lesson(guest("Ana", "Novice", type = "9"))))
        assertEquals(emptyList<String>(), change(before, calendar(standby, lesson())))
    }

    @Test
    fun `every material edit counts as a change`() {
        val before = calendar(lesson())
        val edits = mapOf(
            "end" to lesson(end = "20:30"),
            "name" to lesson(name = "Private"),
            "level" to lesson(level = "Expert"),
            "requested" to lesson(commissions = """{"id":"1","instructor":{"id":"55"}}"""),
            "guest removed" to lesson(ana),
            "guest swapped" to lesson(ana, guest("Cat", "Novice")),
            "guest level" to lesson(ana, guest("Ben", "Expert")),
            "same guest twice" to lesson(ana, ana, ben),
        )
        for ((name, edited) in edits) assertEquals(name, listOf("1 shift edited"), change(before, calendar(edited)))
    }

    @Test
    fun `another instructor's request doesn't count`() {
        assertEquals(calendar(lesson()), calendar(lesson(commissions = """{"id":"1","instructor":{"id":"56"}}""")))
    }

    @Test
    fun `added and removed entries count as changes`() {
        assertEquals(listOf("2 shifts added"), change(calendar(), calendar(standby, lesson())))
        assertEquals(listOf("1 shift removed"), change(calendar(standby, lesson()), calendar(lesson())))
        assertEquals(listOf("1 availability block added"), change(calendar(), calendar(availability = listOf(dayOff))))
    }

    @Test
    fun `availability isn't work, but stand-by pay is`() {
        assertFalse(calendar(availability = listOf(dayOff)).hasWork)
        assertTrue(calendar(standby).hasWork)
    }

    @Test
    fun `a bad answer is never an empty calendar`() {
        val bad = mapOf(
            "empty" to "",
            "web page" to "<html>Sign in to Wi-Fi</html>",
            "cut short" to body(listOf(standby)).dropLast(3),
            "JSON but not an object" to "[]",
            "no data" to "{}",
            "null data" to """{"data":null}""",
            "null list" to """{"data":{"availabilitiesOfEmployee":[],"shiftsOfEmployee":null}}""",
            "one list missing" to """{"data":{"shiftsOfEmployee":[]}}""",
            "partial error" to """{"errors":[{"message":"x"}],"data":{"availabilitiesOfEmployee":[],"shiftsOfEmployee":[]}}""",
            "no ID" to body(listOf(standby.replace("\"1001\"", "null"))),
            "no start" to body(listOf(standby.replace("start", "begin"))),
            "bad time" to body(listOf(standby.replace("2026-12-27T15:30:00.000Z", "soon"))),
            "null shift" to body(listOf("null")),
            "same ID twice" to body(listOf(standby, standby)),
        )
        for ((name, text) in bad) assertTrue(name, read(text) is Answer.Invalid)
        assertEquals(Answer.Invalid("HTTP 500"), read(body(listOf()), status = 500))
    }

    @Test
    fun `a rejected token is recognized whatever the status`() {
        val text = """{"errors":[{"message":"x","extensions":{"code":"UNAUTHENTICATED"}}]}"""
        assertEquals(Answer.TokenRejected, read(text, status = 500))
        assertEquals(Answer.TokenRejected, read(text))
    }

    @Test
    fun `reads the first employee`() {
        assertEquals(Answer.Valid("55"), readEmployeeId(200, """{"data":{"employeesFromUser":[{"id":"55"},{"id":"56"}]}}"""))
        assertEquals(Answer.Invalid("no employee for this login"), readEmployeeId(200, """{"data":{"employeesFromUser":[]}}"""))
    }
}
