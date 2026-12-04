package com.julianlam.calscribe.network

import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.julianlam.calscribe.data.Ics
import com.julianlam.calscribe.data.ParsedEvent

class CalDavException(message: String) : Exception(message)

/**
 * Minimal CalDAV client for Fastmail.
 *
 * Endpoint (per Fastmail's "Server names and ports" help page):
 *   https://caldav.fastmail.com/  with basic auth (email + app password).
 *
 * The calendar home collection lives at
 *   /dav/calendars/user/<full email>/
 * and the principal's calendars are discovered with a Depth-1 PROPFIND.
 */
class CalDavClient(
	private val email: String,
	password: String,
) {

	companion object {
		const val BASE = "https://caldav.fastmail.com"
		val REASON = Pattern.compile("<\\w+:human-readable[^>]*>(.*?)</\\w+:human-readable>", Pattern.DOTALL)
		val CALENDAR_DATA = Pattern.compile("<\\w+:calendar-data[^>]*>(.*?)</\\w+:calendar-data>", Pattern.DOTALL)
		val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
	}

	private val auth = "Basic " +
		Base64.getEncoder().encodeToString("$email:$password".toByteArray())

	private val icsMedia = "text/calendar; charset=utf-8".toMediaType()
	private val xmlMedia = "application/xml; charset=utf-8".toMediaType()

	fun principalUrl(): String = "$BASE/dav/calendars/user/$email/"

	/** Lists the user's calendars (PROPFIND Depth 1 on the principal). */
	suspend fun listCalendars(): List<CalDavCalendar> = io {
		// The propfind element itself must be in the DAV: namespace; using the
		// CalDAV namespace there makes Cyrus reject the request with 400.
		val body = """<?xml version="1.0" encoding="utf-8"?>
<D:propfind xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
  <D:prop>
    <D:resourcetype/>
    <D:displayname/>
    <D:current-user-privilege-set/>
  </D:prop>
</D:propfind>
		"""
		val xml = http(
			"PROPFIND", principalUrl(), body.toRequestBody(xmlMedia),
			extraHeaders = mapOf("Depth" to "1", "Content-Type" to "application/xml"),
			expect = intArrayOf(207),
		)
		PropfindParser.parse(xml, principalUrl())
			.sortedBy { it.displayName.lowercase(Locale.ROOT) }
	}

	/**
	 * Fetches the ICS of the events in [calendarHref] that overlap
	 * [start]..[end] (CalDAV REPORT with a time-range filter).
	 */
	suspend fun queryEvents(calendarHref: String, start: ZonedDateTime, end: ZonedDateTime): String = io {
		val body = """<?xml version="1.0" encoding="utf-8"?>
<C:calendar-query xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">
  <D:prop>
    <C:calendar-data/>
  </D:prop>
  <C:filter>
    <C:comp-filter name="VCALENDAR">
      <C:comp-filter name="VEVENT">
        <C:time-range start="${start.withZoneSameInstant(ZoneOffset.UTC).format(STAMP)}" end="${end.withZoneSameInstant(ZoneOffset.UTC).format(STAMP)}"/>
      </C:comp-filter>
    </C:comp-filter>
  </C:filter>
</C:calendar-query>
		"""
		val xml = http(
			"REPORT", PropfindParser.resolve(calendarHref, principalUrl()),
			body.toRequestBody(xmlMedia),
			extraHeaders = mapOf("Depth" to "1", "Content-Type" to "application/xml"),
			expect = intArrayOf(207),
		)
		CALENDAR_DATA.matcher(xml).run {
			val parts = mutableListOf<String>()
			while (find()) parts += unescape(group(1))
			parts.joinToString("\r\n")
		}
	}

	/** Creates an event in the given calendar. Returns the new resource URL. */
	suspend fun createEvent(calendarHref: String, event: ParsedEvent): String = io {
		val eventUrl = PropfindParser.resolve(calendarHref, principalUrl()).trimEnd('/') +
			"/event-" + UUID.randomUUID() + ".ics"
		http(
			"PUT", eventUrl, Ics.build(event).toRequestBody(icsMedia),
			extraHeaders = mapOf("Content-Type" to "text/calendar; charset=utf-8"),
			expect = intArrayOf(201),
		)
		return@io eventUrl
	}

	/**
	 * Performs an HTTP request with basic auth and returns the response body.
	 * Throws [CalDavException] unless the response code is in [expect].
	 *
	 * Follows redirects manually: OkHttp drops the Authorization header when
	 * a redirect crosses hosts, which would turn a 302 into an unauth 403.
	 * The manual loop mirrors that drop: if the Location points at a
	 * different host, the auth header is removed for that hop so the
	 * basic-auth credentials are never leaked to an unrelated server.
	 */
	private fun http(
		method: String,
		url: String,
		body: okhttp3.RequestBody? = null,
		extraHeaders: Map<String, String> = emptyMap(),
		expect: IntArray,
	): String {
		var request = Request.Builder()
			.url(url)
			.method(method, body)
			.header("Authorization", auth)
			.apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
			.build()
		var resp = HttpClient.client.newCall(request).execute()
		var hops = 0
		while (resp.code in 301..303 && hops < 3) {
			val loc = resp.header("Location") ?: break
			val next = request.url.resolve(loc)!!
			resp.close()
			request = request.newBuilder()
				.url(next)
				.apply { if (next.host != request.url.host) removeHeader("Authorization") }
				.build()
			resp = HttpClient.client.newCall(request).execute()
			hops++
		}
		try {
			val text = resp.body?.string().orEmpty()
			if (resp.code !in expect) {
				throw CalDavException(friendlyError(method, url, resp.code, text))
			}
			return text
		} finally {
			resp.close()
		}
	}

	private fun friendlyError(method: String, url: String, code: Int, body: String): String {
		// Always surface the server's own error text - it names the exact
		// precondition (e.g. DAV:need-privilege) that the generic code hides.
		val reason = extractReason(body)
		when {
			code == 401 -> return "Fastmail rejected the credentials - check the email and app password"
			code == 403 && (reason.contains("privilege", true) || reason.contains("read-only", true)) ->
				return "That calendar is read-only - pick one you can write to ($reason)"
			code == 403 -> return "Fastmail refused the request (HTTP 403)${reason.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}"
		}
		val err = if (body.isBlank()) "" else ": " + body.take(300)
		return "$method -> HTTP $code$url$err"
	}

	/** Pulls the human-readable <D:human-readable> / <D:desc> text out of a DAV error body. */
	private fun extractReason(body: String): String =
		REASON.matcher(body).run {
			val parts = mutableListOf<String>()
			while (find()) parts += unescape(group(1))
			parts.joinToString(" ")
		}.trim()
		.ifEmpty { body.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim() }

	/** Cyrus wraps text values in CDATA; the raw wrapper would leak into the UI. */
	private fun unescape(s: String): String {
		val t = s.trim()
		return if (t.startsWith("<![CDATA[") && t.endsWith("]]>")) {
			t.removePrefix("<![CDATA[").removeSuffix("]]>").trim()
		} else t
	}

	private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}
