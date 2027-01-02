package io.github.sjbrown.lineupwatch.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The portal's answer to a request. Anything not known to be good is [Invalid], never "no work". */
sealed interface Answer<out T> {
    data class Valid<T>(val value: T) : Answer<T>

    /** The portal didn't accept the access token. */
    data object TokenRejected : Answer<Nothing>

    data class Invalid(val reason: String) : Answer<Nothing>
}

fun readCalendar(status: Int, body: String, day: LocalDate, employeeId: String): Answer<Calendar> =
    readAnswer(status, body) { data ->
        val shifts = data.list("shiftsOfEmployee").map { shift(it.asObject("shift"), employeeId) }
        val blocks = data.list("availabilitiesOfEmployee").map { availability(it.asObject("availability block")) }
        requireUniqueIds("shift", shifts)
        requireUniqueIds("availability block", blocks)
        Calendar(day, shifts.sortedBy { it.id }, blocks.sortedBy { it.id })
    }

/** The portal lists the employees a login belongs to, and uses the first. */
fun readEmployeeId(status: Int, body: String): Answer<String> = readAnswer(status, body) { data ->
    val first = data.list("employeesFromUser").firstOrNull() ?: throw BadAnswer("no employee for this login")
    first.asObject("employee").requiredText("id")
}

private class BadAnswer(message: String) : Exception(message)

private fun <T> readAnswer(status: Int, body: String, read: (JsonObject) -> T): Answer<T> {
    val root = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }
    // Checked before the status, because the portal sends this with HTTP 500.
    val errors = root?.get("errors")
    if ((errors as? JsonArray).orEmpty().any { errorCode(it) == "UNAUTHENTICATED" }) return Answer.TokenRejected
    return try {
        when {
            status != 200 -> throw BadAnswer("HTTP $status")
            root == null -> throw BadAnswer("not JSON")
            errors != null && errors != JsonNull -> throw BadAnswer("the portal reported an error")
        }
        Answer.Valid(read(root!!.requiredObject("data")))
    } catch (e: BadAnswer) {
        Answer.Invalid(e.message!!)
    }
}

private fun errorCode(error: JsonElement): String? {
    val extensions = (error as? JsonObject)?.get("extensions") as? JsonObject
    return (extensions?.get("code") as? JsonPrimitive)?.contentOrNull
}

private fun shift(shift: JsonObject, employeeId: String) = Shift(
    id = shift.requiredText("id"),
    start = shift.time("start"),
    end = shift.time("end"),
    label = shift.text("label"),
    locationId = shift.obj("worklocation")?.text("id"),
    lesson = shift.obj("activitysession")?.let { lesson(it, employeeId) },
)

private fun lesson(session: JsonObject, employeeId: String): Lesson {
    val group = session.obj("group")
    val activity = group?.obj("activity")
    val activityType = activity?.obj("type")?.text("id")
    return Lesson(
        groupId = group?.text("id"),
        name = group?.obj("variant")?.text("name"),
        activityId = activity?.text("id"),
        locationId = group?.obj("worklocation")?.text("id"),
        levels = levels(group),
        requested = group?.objects("commissions").orEmpty()
            .any { it.obj("instructor")?.text("id") == employeeId },
        guests = session.objects("participants")
            .map { guest(it.obj("person"), activityType) }
            .sortedWith(compareBy({ it.name }, { it.levels.toString() })),
    )
}

/** Guests can have a profile for each sport. Only the one for this lesson counts. */
private fun guest(person: JsonObject?, activityType: String?) = Guest(
    name = listOfNotNull(person?.text("firstname"), person?.text("lastname")).joinToString(" "),
    levels = person?.objects("activityprofiles").orEmpty()
        .filter { it.obj("activitytype")?.text("id") == activityType }
        .flatMap(::levels)
        .sorted(),
)

/** Fields such as "Ski: Beginner". The portal names the value differently for each type of field. */
private fun levels(holder: JsonObject?): List<String> = holder?.objects("fieldValues").orEmpty().map { field ->
    val value = listOf("stringValue", "listValue", "integerValue", "booleanValue")
        .firstNotNullOfOrNull { key -> field[key].takeUnless { it == null || it == JsonNull } }
    val text = when (value) {
        is JsonArray -> value.map { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() }.sorted().joinToString(", ")
        is JsonPrimitive -> value.contentOrNull
        else -> value?.toString()
    }
    "${field.text("fieldName")}: ${text.orEmpty()}"
}.sorted()

private fun availability(block: JsonObject) = Availability(
    id = block.requiredText("id"),
    start = block.time("start"),
    end = block.time("end"),
    typeId = block.obj("type")?.text("id"),
)

private fun requireUniqueIds(noun: String, entries: List<Entry>) {
    if (entries.distinctBy { it.id }.size != entries.size) throw BadAnswer("two entries with the same $noun ID")
}

private fun JsonElement.asObject(what: String) = this as? JsonObject ?: throw BadAnswer("$what isn't an object")

private fun JsonObject.requiredObject(key: String) = obj(key) ?: throw BadAnswer("no $key")

/** Null if absent or null, because the portal leaves optional parts empty. */
private fun JsonObject.obj(key: String): JsonObject? = when (val value = get(key)) {
    null, JsonNull -> null
    else -> value.asObject(key)
}

private fun JsonObject.list(key: String) = get(key) as? JsonArray ?: throw BadAnswer("no $key list")

private fun JsonObject.objects(key: String): List<JsonObject> = when (get(key)) {
    null, JsonNull -> emptyList()
    else -> list(key).map { it.asObject(key) }
}

private fun JsonObject.text(key: String): String? = when (val value = get(key)) {
    null -> null
    is JsonPrimitive -> value.contentOrNull
    else -> throw BadAnswer("$key isn't text")
}

private fun JsonObject.requiredText(key: String) =
    text(key)?.takeIf { it.isNotBlank() } ?: throw BadAnswer("an entry has no $key")

private fun JsonObject.time(key: String): Instant = try {
    Instant.parse(requiredText(key))
} catch (_: DateTimeException) {
    throw BadAnswer("$key isn't a time")
}
