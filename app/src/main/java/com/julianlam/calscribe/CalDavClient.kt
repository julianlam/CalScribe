package com.julianlam.calscribe

import java.net.URI
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class CalDavCalendar(val href: String, val displayName: String, val writable: Boolean)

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
		val HREF = Pattern.compile("<\\w+:href[^>]*>(.*?)</\\w+:href>", Pattern.DOTALL)
		// Fastmail (Cyrus) returns "displayname" without a hyphen
		val DISPLAY_NAME = Pattern.compile("<\\w+:display-?name[^>]*>(.*?)</\\w+:display-?name>", Pattern.DOTALL)
		val RESPONSE_BLOCK = Pattern.compile("</D:response>")
		val REASON = Pattern.compile("<\\w+:human-readable[^>]*>(.*?)</\\w+:human-readable>", Pattern.DOTALL)
	}

	private val client = OkHttpClient.Builder()
		.connectTimeout(30, TimeUnit.SECONDS)
		.readTimeout(60, TimeUnit.SECONDS)
		.build()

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
		RESPONSE_BLOCK.split(xml)
			.mapNotNull { block ->
				val href = HREF.matcher(block).run { if (find()) group(1) else null }
					?: return@mapNotNull null
				if (!block.contains("calendar")) return@mapNotNull null
				// Skip iMIP scheduling mailboxes; only real calendar collections
				// are useful for adding events.
				if (href.endsWith("Inbox/") || href.endsWith("Outbox/")) return@mapNotNull null
				val name = DISPLAY_NAME.matcher(block).run { if (find()) unescape(group(1)) else null }
					?: href.trimEnd('/').substringAfterLast('/')
				// write-content (or DAV:all) in current-user-privilege-set means
				// the account can add events to this calendar.
				val writable = block.contains("write-content") || block.contains(">all<")
				CalDavCalendar(resolve(href), name, writable)
			}
			.sortedBy { it.displayName.lowercase() }
	}

	/** Creates an event in the given calendar. Returns the new resource URL. */
	suspend fun createEvent(calendarHref: String, event: ParsedEvent): String = io {
		val eventUrl = resolve(calendarHref).trimEnd('/') +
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
	 */
	private fun http(
		method: String,
		url: String,
		body: okhttp3.RequestBody? = null,
		extraHeaders: Map<String, String> = emptyMap(),
		expect: IntArray,
	): String {
		val request = Request.Builder()
			.url(url)
			.method(method, body)
			.header("Authorization", auth)
			.apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
			.build()
		var resp = client.newCall(request).execute()
		var hops = 0
		while (resp.code in 301..303 && hops < 3) {
			val loc = resp.header("Location") ?: break
			resp.close()
			resp = client.newCall(
				request.newBuilder().url(request.url.resolve(loc)!!).build()
			).execute()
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

	/**
	 * Resolves a DAV:href per RFC 5323 §10.2: relative hrefs are resolved
	 * against the *request URI* (the principal), not the site root. Cyrus
	 * returns bare names like "Personal" - gluing those to the host yields
	 * "Mailbox does not exist" on PUT.
	 */
	private fun resolve(href: String): String =
		runCatching { URI(href) }
			.map { if (it.isAbsolute) it else URI(principalUrl()).resolve(it) }
			.getOrDefault(URI(principalUrl()).resolve(href))
			.toString()

	/** Cyrus wraps text values in CDATA; the raw wrapper would leak into the UI. */
	private fun unescape(s: String): String {
		val t = s.trim()
		return if (t.startsWith("<![CDATA[") && t.endsWith("]]>")) {
			t.removePrefix("<![CDATA[").removeSuffix("]]>").trim()
		} else t
	}

	private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }
}
