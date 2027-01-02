package io.github.sjbrown.lineupwatch.portal

import io.github.sjbrown.lineupwatch.core.Answer
import io.github.sjbrown.lineupwatch.core.Calendar
import io.github.sjbrown.lineupwatch.core.readCalendar
import io.github.sjbrown.lineupwatch.core.readEmployeeId
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal class CalendarApi(private val config: PortalConfig, private val connection: Connection) {
    fun employeeId(token: Token): Answer<String> {
        val reply = post(token, "EmployeesFromUser", EMPLOYEE_QUERY, buildJsonObject { })
        return readEmployeeId(reply.status, reply.body)
    }

    fun calendar(token: Token, employeeId: String, day: LocalDate, zone: ZoneId): Answer<Calendar> {
        val input = buildJsonObject {
            put("employeeId", employeeId)
            put("from", utc(day.atStartOfDay(zone).toInstant()))
            put("to", utc(day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)))
        }
        val variables = buildJsonObject {
            put("availabilityInput", input)
            put("shiftInput", input)
        }
        val reply = post(token, "AvailabilitiesAndShifts", CALENDAR_QUERY, variables)
        return readCalendar(reply.status, reply.body, day, employeeId)
    }

    private fun post(token: Token, operation: String, query: String, variables: JsonObject): Reply {
        connection.secrets.add(token.value)
        val body = buildJsonObject {
            put("operationName", operation)
            put("variables", variables)
            put("query", query)
        }.toString()
        val request = Request.Builder().url(config.apiUrl)
            .header("Authorization", "Bearer ${token.value}")
            .header("Accept", "application/json")
            .header("Origin", config.portalUrl)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        return connection.send(request, loggedBody = body)
    }
}

private val UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

private fun utc(time: Instant) = UTC.format(time)

private const val EMPLOYEE_QUERY = "query EmployeesFromUser { employeesFromUser { id } }"

private const val FIELD_VALUES = """fieldValues {
  ... on ActivityfieldValueboolean { fieldName booleanValue: value }
  ... on ActivityfieldValueinteger { fieldName integerValue: value }
  ... on ActivityfieldValuelist { fieldName listValue: value }
  ... on ActivityfieldValuestring { fieldName stringValue: value }
}"""

/** The portal's own query, without guests' birthdays and other fields the app doesn't compare. */
private const val CALENDAR_QUERY = """query AvailabilitiesAndShifts(${'$'}availabilityInput: AvailabilitiesOfEmployeeInput!, ${'$'}shiftInput: ShiftsOfEmployeeInput!) {
  availabilitiesOfEmployee(input: ${'$'}availabilityInput) { id start end type { id } }
  shiftsOfEmployee(input: ${'$'}shiftInput) {
    id start end label
    worklocation { id }
    activitysession {
      participants { person { firstname lastname activityprofiles { activitytype { id } $FIELD_VALUES } } }
      group {
        id
        variant { name }
        $FIELD_VALUES
        commissions { id instructor { id } }
        activity { id type { id } }
        worklocation { id }
      }
    }
  }
}"""
