package com.julianlam.calscribe.network

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OpenRouterClientTest {

	@Test
	fun parsesFullEvent() {
		val e = OpenRouterClient.toEvent(
			"""{"title":"Dentist","date":"2026-07-16","time":"14:00","endTime":"15:00","location":"12 Main St"}"""
		)
		assertEquals("Dentist", e.title)
		assertEquals(LocalDate.of(2026, 7, 16), e.date)
		assertEquals(LocalTime.of(14, 0), e.time)
		assertEquals(LocalTime.of(15, 0), e.endTime)
		assertEquals("12 Main St", e.location)
	}

	@Test
	fun parsesAllDayEvent() {
		val e = OpenRouterClient.toEvent(
			"""{"title":"Holiday","date":"2026-12-25","time":null,"endTime":null,"location":null}"""
		)
		assertTrue(e.isAllDay)
		assertNull(e.endTime)
		assertNull(e.location)
	}

	@Test
	fun toleratesMarkdownFencesAndProse() {
		val e = OpenRouterClient.toEvent(
			"Sure! Here is the event:\n```json\n" +
				"""{"title":"Lunch","date":"2026-07-20","time":"12:30","endTime":null,"location":null}""" +
				"\n```\nLet me know if you need changes."
		)
		assertEquals("Lunch", e.title)
		assertEquals(LocalTime.of(12, 30), e.time)
	}

	@Test
	fun literalNullStringsAreTreatedAsAbsent() {
		val e = OpenRouterClient.toEvent(
			"""{"title":"Gym","date":"2026-07-18","time":"null","endTime":"null","location":"null"}"""
		)
		assertTrue(e.isAllDay)
		assertNull(e.endTime)
		assertNull(e.location)
	}

	@Test
	fun blankFieldsAreTreatedAsAbsent() {
		val e = OpenRouterClient.toEvent(
			"""{"title":"Run","date":"2026-07-18","time":"  ","endTime":"","location":""}"""
		)
		assertTrue(e.isAllDay)
		assertNull(e.location)
	}

	@Test
	fun missingJsonThrows() {
		try {
			OpenRouterClient.toEvent("I cannot help with that.")
			fail("expected CalScribeException")
		} catch (e: CalScribeException) {
			assertTrue(e.message!!.contains("no JSON"))
		}
	}

	@Test
	fun emptyTitleThrows() {
		try {
			OpenRouterClient.toEvent("""{"title":"","date":"2026-07-18","time":null,"endTime":null,"location":null}""")
			fail("expected CalScribeException")
		} catch (e: CalScribeException) {
			assertTrue(e.message!!.contains("doesn't look like a calendar event"))
		}
	}

	@Test
	fun badDateThrows() {
		try {
			OpenRouterClient.toEvent("""{"title":"X","date":"someday","time":null,"endTime":null,"location":null}""")
			fail("expected CalScribeException")
		} catch (e: CalScribeException) {
			assertTrue(e.message!!.contains("bad date"))
		}
	}

	@Test
	fun badTimeThrows() {
		try {
			OpenRouterClient.toEvent("""{"title":"X","date":"2026-07-18","time":"25:99","endTime":null,"location":null}""")
			fail("expected CalScribeException")
		} catch (e: CalScribeException) {
			assertTrue(e.message!!.contains("bad time"))
		}
	}
}
