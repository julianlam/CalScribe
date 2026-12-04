package com.julianlam.calscribe.network

import java.io.StringReader
import java.net.URI
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class CalDavCalendar(val href: String, val displayName: String, val writable: Boolean)

/**
 * Parses a DAV:propfind (Depth 1) response body into [CalDavCalendar]s.
 *
 * Pure on the XML text so it can be unit-tested against fixture responses.
 * Element names are matched without namespace prefixes, so the response
 * parses regardless of the prefix the server echoes (the old regex parser
 * was hard-coded to "D:").
 */
object PropfindParser {

	fun parse(xml: String, principalUrl: String): List<CalDavCalendar> {
		val parser = XmlPullParserFactory.newInstance().newPullParser()
		parser.setInput(StringReader(xml))

		val calendars = mutableListOf<CalDavCalendar>()
		var inResponse = false
		var inResourceType = false
		var inPrivSet = false
		var inHref = false
		var inName = false
		var isCalendar = false
		var writable = false
		var href: String? = null
		var displayName: String? = null
		val text = StringBuilder()

		var event = parser.eventType
		while (event != XmlPullParser.END_DOCUMENT) {
			// getName() returns the prefixed name ("D:response"); strip the
			// prefix so matching is namespace-prefix-agnostic. null on non-tag
			// events.
			val name = if (event == XmlPullParser.START_TAG || event == XmlPullParser.END_TAG) {
				parser.name.substringAfter(':')
			} else ""
			when (event) {
				XmlPullParser.START_TAG -> when (name) {
					"response" -> {
						inResponse = true
						isCalendar = false
						writable = false
						href = null
						displayName = null
					}
					"resourcetype" -> inResourceType = true
					"calendar" -> if (inResourceType) isCalendar = true
					"current-user-privilege-set" -> inPrivSet = true
					"write-content", "all" -> if (inPrivSet) writable = true
					"href" -> if (inResponse && href == null) {
						inHref = true
						text.setLength(0)
					}
					"displayname", "display-name" -> if (inResponse && displayName == null) {
						inName = true
						text.setLength(0)
					}
				}

				XmlPullParser.TEXT -> if (inHref || inName) text.append(parser.text)

				XmlPullParser.END_TAG -> when (name) {
					"resourcetype" -> inResourceType = false
					"current-user-privilege-set" -> inPrivSet = false
					"href" -> if (inHref) {
						inHref = false
						href = text.toString().trim()
					}
					"displayname", "display-name" -> if (inName) {
						inName = false
						displayName = text.toString().trim()
					}
					"response" -> {
						inResponse = false
						val h = href
						// Only real calendar collections (resourcetype contains a
						// calendar element), not plain DAV collections, and skip
						// iMIP scheduling mailboxes - only real calendar
						// collections are useful for adding events.
						if (h != null && isCalendar && !h.endsWith("Inbox/") && !h.endsWith("Outbox/")) {
							val name = displayName?.takeIf { it.isNotEmpty() }
								?: h.trimEnd('/').substringAfterLast('/')
							calendars += CalDavCalendar(resolve(h, principalUrl), name, writable)
						}
					}
				}
			}
			event = parser.next()
		}
		return calendars
	}

	/**
	 * Extracts the `<calendar-data>` bodies from a CalDAV REPORT
	 * (calendar-query) response, one ICS document per response resource.
	 *
	 * Like [parse], element names are matched without their namespace
	 * prefix. Unlike a regex over the raw XML, the pull parser decodes
	 * character entities and CDATA wrappers, so ICS payloads come back
	 * verbatim (e.g. an escaped "Tom &amp; Jerry" title decodes to
	 * "Tom & Jerry").
	 */
	fun parseCalendarData(xml: String): List<String> {
		val parser = XmlPullParserFactory.newInstance().newPullParser()
		parser.setInput(StringReader(xml))

		val results = mutableListOf<String>()
		var inCalendarData = false
		val text = StringBuilder()

		var event = parser.eventType
		while (event != XmlPullParser.END_DOCUMENT) {
			val name = if (event == XmlPullParser.START_TAG || event == XmlPullParser.END_TAG) {
				parser.name.substringAfter(':')
			} else ""
			when (event) {
				XmlPullParser.START_TAG -> if (name == "calendar-data") {
					inCalendarData = true
					text.setLength(0)
				}

				XmlPullParser.TEXT -> if (inCalendarData) text.append(parser.text)

				XmlPullParser.END_TAG -> if (name == "calendar-data") {
					inCalendarData = false
					results += text.toString()
				}
			}
			event = parser.next()
		}
		return results
	}

	/**
	 * Resolves a DAV:href per RFC 5323 §10.2: relative hrefs are resolved
	 * against the *request URI* (the principal), not the site root. Cyrus
	 * returns bare names like "Personal" - gluing those to the host yields
	 * "Mailbox does not exist" on PUT.
	 */
	fun resolve(href: String, principalUrl: String): String =
		runCatching { URI(href) }
			.map { if (it.isAbsolute) it else URI(principalUrl).resolve(it) }
			.getOrDefault(URI(principalUrl).resolve(href))
			.toString()
}
