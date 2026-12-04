package com.julianlam.calscribe.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * An event parsed from a CalDAV ICS document.
 * [start] is in the device's local time; [allDay] events start at midnight.
 */
data class IcsEvent(
	val title: String,
	val start: LocalDateTime,
	val end: LocalDateTime?,
	val allDay: Boolean,
	val location: String?,
)

/**
 * Builds RFC 5545 ICS for a [ParsedEvent], and parses the ICS documents
 * CalDAV servers return.
 *
 * All-day events use DATE values with an exclusive DTEND (+1 day).
 * Timed events are written as floating local time (no TZID) with a
 * 1-hour duration.
 */
object Ics {

	private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
	private val TIME = DateTimeFormatter.ofPattern("HHmmss")
	private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
	private val LOCAL_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
	private val UTC_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

	fun build(event: ParsedEvent): String {
		val sb = StringBuilder()
		sb.append("BEGIN:VCALENDAR\r\n")
		sb.append("VERSION:2.0\r\n")
		sb.append("PRODID:-//CalScribe//EN\r\n")
		sb.append("BEGIN:VEVENT\r\n")
		sb.append("UID:").append(UUID.randomUUID().toString()).append("@calscribe\r\n")
		sb.append("DTSTAMP:").append(ZonedDateTime.now(ZoneOffset.UTC).format(STAMP)).append("\r\n")
		if (event.isAllDay) {
			sb.append("DTSTART;VALUE=DATE:").append(event.date.format(DATE)).append("\r\n")
			sb.append("DTEND;VALUE=DATE:").append(event.date.plusDays(1).format(DATE)).append("\r\n")
		} else {
			val start = event.date.atTime(event.time)
			// Explicit end time from a range, else the default 1-hour duration.
			// An end not after the start means an overnight range ("10pm to 2am").
			val end = event.endTime?.let {
				val e = event.date.atTime(it)
				if (e.isAfter(start)) e else e.plusDays(1)
			} ?: start.plusHours(1)
			sb.append("DTSTART:").append(start.format(DATE)).append("T").append(start.format(TIME)).append("\r\n")
			sb.append("DTEND:").append(end.format(DATE)).append("T").append(end.format(TIME)).append("\r\n")
		}
		sb.append("SUMMARY:").append(escape(event.title)).append("\r\n")
		event.location?.let { sb.append("LOCATION:").append(escape(it)).append("\r\n") }
		sb.append("END:VEVENT\r\n")
		sb.append("END:VCALENDAR\r\n")
		return fold(sb.toString())
	}

	/**
	 * Parses a VCALENDAR document into its VEVENTs.
	 *
	 * Handles the shapes CalDAV servers return: DATE values, floating local
	 * datetimes, and UTC ("Z") datetimes. TZID'd datetimes are read as local
	 * time - the app writes floating time, and this is display-only.
	 */
	fun parse(ics: String): List<IcsEvent> {
		// Unfold (RFC 5545 §3.1): a line break followed by a space/tab continues a line.
		val unfolded = ics.replace(Regex("\r?\n[ \t]"), "").replace("\r\n", "\n")
		val events = mutableListOf<IcsEvent>()
		var props: MutableMap<String, String>? = null
		unfolded.lineSequence().forEach { line ->
			val upper = line.uppercase(Locale.ROOT)
			when {
				upper.startsWith("BEGIN:VEVENT") -> props = mutableMapOf()

				upper.startsWith("END:VEVENT") -> {
						props?.let { p ->
							// Keys are stored as "NAME;params" so VALUE=DATE survives.
							fun valueFor(name: String): String? =
								p.keys.firstOrNull { it.startsWith(name) }?.let { p[it] }
							val startKey = p.keys.firstOrNull { it.startsWith("DTSTART") } ?: return@let
							events += IcsEvent(
								title = (valueFor("SUMMARY") ?: "").ifBlank { "Untitled event" },
								start = parseStamp(startKey, p[startKey]!!),
								end = p.keys.firstOrNull { it.startsWith("DTEND") }?.let { k -> parseStamp(k, p[k]!!) },
								allDay = startKey.contains("VALUE=DATE"),
								location = valueFor("LOCATION"),
							)
						}
						props = null
					}

				props != null && line.contains(':') -> {
					val idx = line.indexOf(':')
					props[line.substring(0, idx).uppercase(Locale.ROOT)] = unescape(line.substring(idx + 1).trim())
				}
			}
		}
		return events
	}

	/** Reads a DTSTART/DTEND value given its (parameterised) property name. */
	private fun parseStamp(params: String, value: String): LocalDateTime {
		val upper = params.uppercase(Locale.ROOT)
		return when {
			upper.contains("VALUE=DATE") -> LocalDate.parse(value, DATE).atStartOfDay()
			value.endsWith("Z") ->
				ZonedDateTime.parse(value, UTC_STAMP).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
			value.length >= 15 && value[8] == 'T' -> LocalDateTime.parse(value, LOCAL_STAMP)
			else -> LocalDateTime.now()
		}
	}

	/** RFC 5545 §3.3.11 text unescaping (newlines collapse to spaces for display). */
	private fun unescape(s: String) = s
		.replace("\\n", " ")
		.replace("\\N", " ")
		.replace("\\,", ",")
		.replace("\\;", ";")
		.replace("\\\\", "\\")

	private fun escape(s: String) = s
		.replace("\\", "\\\\")
		.replace(";", "\\;")
		.replace(",", "\\,")
		.replace("\r\n", "\\n")
		.replace("\n", "\\n")

	/** RFC 5545 §3.1: lines SHOULD NOT exceed 75 octets; fold with a leading space. */
	private fun fold(ics: String): String {
		val out = StringBuilder()
		ics.lineSequence().forEach { line -> out.append(foldLine(line)) }
		return out.toString()
	}

	private fun foldLine(line: String): String {
		if (line.toByteArray().size <= 75) return "$line\r\n"
		val out = StringBuilder()
		var rest = line
		var first = true
		while (rest.isNotEmpty()) {
			val limit = if (first) 75 else 74
			var octets = 0
			var j = 0
			while (j < rest.length) {
				// Advance whole code points: a lone UTF-16 surrogate would
				// measure as one byte (its replacement char) instead of the
				// 3-4 octets the character actually costs, splitting emoji
				// across fold boundaries and corrupting them.
				val cp = rest.codePointAt(j)
				val size = utf8Size(cp)
				if (octets + size > limit) break
				octets += size
				j += Character.charCount(cp)
			}
			if (j == 0) j = 1
			out.append(if (first) "" else " ").append(rest, 0, j).append("\r\n")
			rest = rest.substring(j)
			first = false
		}
		return out.toString()
	}

	/** UTF-8 octet length of a single Unicode code point. */
	private fun utf8Size(cp: Int): Int = when {
		cp < 0x80 -> 1
		cp < 0x800 -> 2
		cp < 0x10000 -> 3
		else -> 4
	}
}
