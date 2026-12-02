package com.julianlam.calscribe.data

import java.time.LocalDate
import java.time.LocalTime

/**
 * A calendar event parsed from free-form text.
 * [time] == null means an all-day event.
 */
data class ParsedEvent(
	val title: String,
	val date: LocalDate,
	val time: LocalTime?,
	val location: String?,
	/** Explicit end time from a range ("4 to 6 pm"); null = default 1 hour. */
	val endTime: LocalTime? = null,
) {
	val isAllDay: Boolean get() = time == null
}
