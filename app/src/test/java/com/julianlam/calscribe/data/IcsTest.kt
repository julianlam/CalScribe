package com.julianlam.calscribe.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
	fun foldBoundaryMidEmojiIsNotSplit() {
		// 74 ASCII octets + an emoji: an emoji straddles the 75-octet limit
		// when surrogate halves are measured as single (replacement) chars.
		val title = "x".repeat(74) + "🎉" + "y".repeat(100)
		val ics = Ics.build(event(title = title))
		val lines = ics.split("\r\n")
		for (line in lines) {
			assertTrue("line exceeds 75 octets: $line", line.toByteArray().size <= 75)
		}
		val unfolded = ics.replace("\r\n ", "")
		assertTrue(unfolded.contains("SUMMARY:$title"))
	}

	@Test
	fun locationIsIncludedWhenPresent() {
		val ics = Ics.build(ParsedEvent("E", LocalDate.of(2026, 7, 15), null, "Café; 12 Main"))
		assertTrue(ics.contains("LOCATION:Café\\; 12 Main"))
	}

	@Test
	fun parseRoundTripsBuiltEvents() {
		val events = Ics.parse(Ics.build(event(title = "Dentist, 12 Main", time = LocalTime.of(14, 30))))
		assertEquals(1, events.size)
		val ev = events.single()
		assertEquals("Dentist, 12 Main", ev.title)
		assertEquals(LocalDate.of(2026, 7, 15).atTime(14, 30), ev.start)
		assertFalse(ev.allDay)
	}

	@Test
	fun parseAllDayEventStartsAtMidnight() {
		val events = Ics.parse(Ics.build(event()))
		val ev = events.single()
		assertTrue(ev.allDay)
		assertEquals(LocalDate.of(2026, 7, 15).atStartOfDay(), ev.start)
	}

	@Test
	fun parseReadsUtcAndFloatingDatetimes() {
		val ics = """BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:Utc event
DTSTART:20260715T140000Z
END:VEVENT
BEGIN:VEVENT
SUMMARY:Float event
DTSTART:20260715T140000
END:VEVENT
END:VCALENDAR
"""
		val events = Ics.parse(ics)
		assertEquals(2, events.size)
		val byTitle = events.associateBy { it.title }
		// Floating time is read as local, verbatim.
		assertEquals(LocalDateTime.of(2026, 7, 15, 14, 0), byTitle["Float event"]!!.start)
		// UTC time is converted to the device's zone.
		val expectedUtc = Instant.parse("2026-07-15T14:00:00Z")
			.atZone(ZoneId.systemDefault()).toLocalDateTime()
		assertEquals(expectedUtc, byTitle["Utc event"]!!.start)
	}

	@Test
	fun parseUnescapesAndUnfolds() {
		val ics = """BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:line1\nli
 ne2; with, commas
DTSTART:20260715T140000
END:VEVENT
END:VCALENDAR
"""
		val ev = Ics.parse(ics).single()
		assertEquals("line1 line2; with, commas", ev.title)
	}

	@Test
	fun parseIgnoresEventsWithoutDtstart() {
		val ics = """BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:No start
END:VEVENT
BEGIN:VEVENT
SUMMARY:Real
DTSTART:20260715T140000
END:VEVENT
END:VCALENDAR
"""
		assertEquals(listOf("Real"), Ics.parse(ics).map { it.title })
	}
}
