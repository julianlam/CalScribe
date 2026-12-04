package com.julianlam.calscribe.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PropfindParserTest {

	private val principal = "https://caldav.fastmail.com/dav/calendars/user/me@example.com/"

	/** Shape of a real Fastmail (Cyrus) PROPFIND response: CDATA names, bare relative hrefs. */
	private val fastmailFixture = """<?xml version="1.0" encoding="utf-8"?>
<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
  <D:response>
    <D:href>/dav/calendars/user/me@example.com/</D:href>
    <D:propstat>
      <D:prop>
        <D:resourcetype><D:collection/></D:resourcetype>
        <D:displayname><![CDATA[Calendar Home]]></D:displayname>
        <D:current-user-privilege-set/>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
  <D:response>
    <D:href>Personal</D:href>
    <D:propstat>
      <D:prop>
        <D:resourcetype><D:collection/><C:calendar/></D:resourcetype>
        <D:displayname><![CDATA[Personal]]></D:displayname>
        <D:current-user-privilege-set>
          <D:privilege><D:all/></D:privilege>
        </D:current-user-privilege-set>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
  <D:response>
    <D:href>Work</D:href>
    <D:propstat>
      <D:prop>
        <D:resourcetype><D:collection/><C:calendar/></D:resourcetype>
        <D:displayname>Work</D:displayname>
        <D:current-user-privilege-set>
          <D:privilege><D:read/></D:privilege>
        </D:current-user-privilege-set>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
  <D:response>
    <D:href>Inbox/</D:href>
    <D:propstat>
      <D:prop>
        <D:resourcetype><D:collection/><C:calendar/></D:resourcetype>
        <D:displayname>Inbox</D:displayname>
        <D:current-user-privilege-set>
          <D:privilege><D:write-content/></D:privilege>
        </D:current-user-privilege-set>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
</D:multistatus>
	"""

	@Test
	fun parsesCalendarsAndSkipsNonCalendars() {
		val list = PropfindParser.parse(fastmailFixture, principal)
		assertEquals(2, list.size)
		val personal = list.first { it.displayName == "Personal" }
		assertEquals(principal + "Personal", personal.href)
		assertTrue(personal.writable)
		val work = list.first { it.displayName == "Work" }
		assertFalse(work.writable)
	}

	@Test
	fun relativeHrefsResolveAgainstPrincipal() {
		val list = PropfindParser.parse(fastmailFixture, principal)
		val personal = list.first { it.displayName == "Personal" }
		assertEquals("https://caldav.fastmail.com/dav/calendars/user/me@example.com/Personal", personal.href)
	}

	@Test
	fun cdataWrappersAreStripped() {
		val list = PropfindParser.parse(fastmailFixture, principal)
		assertEquals("Personal", list.first { it.href.endsWith("Personal") }.displayName)
	}

	@Test
	fun absoluteHrefsAreKept() {
		val xml = """<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
			<D:response>
				<D:href>https://caldav.fastmail.com/dav/calendars/user/me@example.com/Home/</D:href>
				<D:propstat><D:prop>
					<D:resourcetype><C:calendar/></D:resourcetype>
					<D:displayname>Home</D:displayname>
					<D:current-user-privilege-set><D:privilege><D:write-content/></D:privilege></D:current-user-privilege-set>
				</D:prop></D:propstat>
			</D:response>
		</D:multistatus>"""
		val list = PropfindParser.parse(xml, principal)
		assertEquals(1, list.size)
		assertEquals("https://caldav.fastmail.com/dav/calendars/user/me@example.com/Home/", list[0].href)
		assertTrue(list[0].writable)
	}

	@Test
	fun worksWithDifferentNamespacePrefixes() {
		// The old regex parser was hard-coded to the "D:" prefix.
		val xml = """<m:multistatus xmlns:m="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
			<m:response>
				<m:href>Team</m:href>
				<m:propstat><m:prop>
					<m:resourcetype><m:collection/><c:calendar/></m:resourcetype>
					<m:displayname>Team</m:displayname>
					<m:current-user-privilege-set><m:privilege><m:write-content/></m:privilege></m:current-user-privilege-set>
				</m:prop></m:propstat>
			</m:response>
		</m:multistatus>"""
		val list = PropfindParser.parse(xml, principal)
		assertEquals(1, list.size)
		assertEquals("Team", list[0].displayName)
		assertTrue(list[0].writable)
	}

	@Test
	fun hyphenatedDisplayNameIsAccepted() {
		val xml = """<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
			<D:response>
				<D:href>Family</D:href>
				<D:propstat><D:prop>
					<D:resourcetype><C:calendar/></D:resourcetype>
					<D:display-name>Family</D:display-name>
					<D:current-user-privilege-set/>
				</D:prop></D:propstat>
			</D:response>
		</D:multistatus>"""
		val list = PropfindParser.parse(xml, principal)
		assertEquals("Family", list[0].displayName)
	}

	@Test
	fun displayNameFallsBackToHrefTail() {
		val xml = """<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
			<D:response>
				<D:href>Projects/</D:href>
				<D:propstat><D:prop>
					<D:resourcetype><C:calendar/></D:resourcetype>
					<D:current-user-privilege-set/>
				</D:prop></D:propstat>
			</D:response>
		</D:multistatus>"""
		val list = PropfindParser.parse(xml, principal)
		assertEquals(1, list.size)
		assertEquals("Projects", list[0].displayName)
	}

	@Test
	fun plainCollectionsWithoutCalendarTypeAreSkipped() {
		val xml = """<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
			<D:response>
				<D:href>NotACalendar</D:href>
				<D:propstat><D:prop>
					<D:resourcetype><D:collection/></D:resourcetype>
					<D:displayname>NotACalendar</D:displayname>
					<D:current-user-privilege-set><D:privilege><D:write-content/></D:privilege></D:current-user-privilege-set>
				</D:prop></D:propstat>
			</D:response>
		</D:multistatus>"""
		assertTrue(PropfindParser.parse(xml, principal).isEmpty())
	}

	@Test
	fun extractsEachCalendarDataBody() {
		val xml = """<?xml version="1.0" encoding="utf-8"?>
<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
  <D:response>
    <D:href>Personal/event-1.ics</D:href>
    <D:propstat>
      <D:prop>
        <C:calendar-data><![CDATA[BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:First
DTSTART:20260715T140000
END:VEVENT
END:VCALENDAR]]></C:calendar-data>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
  <D:response>
    <D:href>Personal/event-2.ics</D:href>
    <D:propstat>
      <D:prop>
        <C:calendar-data><![CDATA[BEGIN:VCALENDAR
BEGIN:VEVENT
SUMMARY:Second
DTSTART:20260715T160000
END:VEVENT
END:VCALENDAR]]></C:calendar-data>
      </D:prop>
      <D:status>HTTP/1.1 200 OK</D:status>
    </D:propstat>
  </D:response>
</D:multistatus>
		"""
		val docs = PropfindParser.parseCalendarData(xml)
		assertEquals(2, docs.size)
		assertTrue(docs[0].contains("SUMMARY:First"))
		assertTrue(docs[1].contains("SUMMARY:Second"))
	}

	@Test
	fun calendarDataDecodesXmlEscapes() {
		// A server may return the ICS as escaped text instead of CDATA;
		// entities must be decoded so titles like "Tom & Jerry" survive.
		val ics = "BEGIN:VCALENDAR\nBEGIN:VEVENT\nSUMMARY:Tom &amp; Jerry &lt;live&gt;\nEND:VEVENT\nEND:VCALENDAR"
		val xml = """<D:multistatus xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
			<D:response>
				<D:href>Personal/event-1.ics</D:href>
				<D:propstat><D:prop><C:calendar-data>$ics</C:calendar-data></D:prop></D:propstat>
			</D:response>
		</D:multistatus>"""
		val docs = PropfindParser.parseCalendarData(xml)
		assertEquals(1, docs.size)
		assertTrue(docs[0].contains("SUMMARY:Tom & Jerry <live>"))
	}

	@Test
	fun calendarDataIgnoresOtherNamespacePrefixes() {
		val xml = """<m:multistatus xmlns:m="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
			<m:response>
				<m:href>Team</m:href>
				<m:propstat><m:prop><c:calendar-data>BEGIN:VCALENDAR\nEND:VCALENDAR</c:calendar-data></m:prop></m:propstat>
			</m:response>
		</m:multistatus>"""
		assertEquals(1, PropfindParser.parseCalendarData(xml).size)
	}

	@Test
	fun resolveHandlesRelativeAndAbsoluteHrefs() {
		assertEquals(principal + "Personal", PropfindParser.resolve("Personal", principal))
		assertEquals("https://other.example/cal/", PropfindParser.resolve("https://other.example/cal/", principal))
	}
}
