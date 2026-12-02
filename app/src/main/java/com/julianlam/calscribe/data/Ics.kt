package com.julianlam.calscribe.data

import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Builds RFC 5545 ICS for a [ParsedEvent].
 *
 * All-day events use DATE values with an exclusive DTEND (+1 day).
 * Timed events use floating local time (no TZID) with a 1-hour duration.
 */
object Ics {

	private val DATE = DateTimeFormatter.ofPattern("yyyyMMdd")
	private val TIME = DateTimeFormatter.ofPattern("HHmmss")
	private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")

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
				val size = rest[j].toString().toByteArray().size
				if (octets + size > limit) break
				octets += size
				j++
			}
			if (j == 0) j = 1
			out.append(if (first) "" else " ").append(rest, 0, j).append("\r\n")
			rest = rest.substring(j)
			first = false
		}
		return out.toString()
	}
}
