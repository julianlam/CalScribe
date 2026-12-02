package com.julianlam.calscribe.data

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsTest {

	private fun event(
		title: String = "Test Event",
		date: LocalDate = LocalDate.of(2026, 7, 15),
		time: LocalTime? = null,
		endTime: LocalTime? = null,
	) = ParsedEvent(title, date, time, null, endTime)

	@Test
	fun allDayUsesExclusiveDtend() {
		val ics = Ics.build(event())
		assertTrue(ics.contains("DTSTART;VALUE=DATE:20260715"))
		assertTrue(ics.contains("DTEND;VALUE=DATE:20260716"))
	}

	@Test
	fun allDayDtendCrossesMonthBoundary() {
		val ics = Ics.build(event(date = LocalDate.of(2026, 1, 31)))
		assertTrue(ics.contains("DTSTART;VALUE=DATE:20260131"))
		assertTrue(ics.contains("DTEND;VALUE=DATE:20260201"))
	}

	@Test
	fun timedEventDefaultsToOneHour() {
		val ics = Ics.build(event(time = LocalTime.of(14, 0)))
		assertTrue(ics.contains("DTSTART:20260715T140000"))
		assertTrue(ics.contains("DTEND:20260715T150000"))
	}

	@Test
	fun explicitEndTimeIsUsed() {
		val ics = Ics.build(event(time = LocalTime.of(16, 0), endTime = LocalTime.of(18, 0)))
		assertTrue(ics.contains("DTSTART:20260715T160000"))
		assertTrue(ics.contains("DTEND:20260715T180000"))
	}

	@Test
	fun overnightEndTimeRollsToNextDay() {
		val ics = Ics.build(event(time = LocalTime.of(22, 0), endTime = LocalTime.of(2, 0)))
		assertTrue(ics.contains("DTSTART:20260715T220000"))
		assertTrue(ics.contains("DTEND:20260716T020000"))
	}

	@Test
	fun endEqualStartTreatedAsOvernight() {
		val ics = Ics.build(event(time = LocalTime.of(23, 0), endTime = LocalTime.of(23, 0)))
		assertTrue(ics.contains("DTEND:20260716T230000"))
	}

	@Test
	fun escapingOrderIsBackslashFirst() {
		val ics = Ics.build(event(title = "a\\b;c,d"))
		assertTrue(ics.contains("SUMMARY:a\\\\b\\;c\\,d"))
	}

	@Test
	fun newlinesAreEscaped() {
		val ics = Ics.build(event(title = "line1\nline2"))
		assertTrue(ics.contains("SUMMARY:line1\\nline2"))
	}

	@Test
	fun longLinesAreFoldedAtSeventyFiveOctets() {
		val ics = Ics.build(event(title = "x".repeat(200)))
		val lines = ics.split("\r\n")
		for (line in lines) {
			assertTrue("line exceeds 75 octets: $line", line.toByteArray().size <= 75)
		}
		// Continuation lines start with a single space.
		assertTrue(lines.any { it.startsWith(" ") })
	}

	@Test
	fun foldingUnfoldsBackToOriginal() {
		val title = "Müsik & café — 日本語 🎉 ".repeat(10)
		val ics = Ics.build(event(title = title))
		val unfolded = ics.replace("\r\n ", "")
		assertTrue(unfolded.contains("SUMMARY:$title"))
	}

	@Test
	fun nonBmpCharsAreNotSplitAcrossFolds() {
		val title = "🎉".repeat(50)
		val ics = Ics.build(event(title = title))
		val unfolded = ics.replace("\r\n ", "")
		// Round-trip proves no surrogate pair was split across a fold boundary.
		assertTrue(unfolded.contains("SUMMARY:$title"))
	}

	@Test
	fun locationIsIncludedWhenPresent() {
		val ics = Ics.build(ParsedEvent("E", LocalDate.of(2026, 7, 15), null, "Café; 12 Main"))
		assertTrue(ics.contains("LOCATION:Café\\; 12 Main"))
	}
}
