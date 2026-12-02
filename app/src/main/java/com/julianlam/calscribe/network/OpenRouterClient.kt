package com.julianlam.calscribe.network

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import com.julianlam.calscribe.data.ParsedEvent

class CalScribeException(message: String) : Exception(message)

/**
 * Calls OpenRouter chat completions to parse free-form text into a
 * [ParsedEvent]. The prompt pins today's date and the device time zone so
 * relative dates ("tomorrow", "dec 5") resolve to concrete local dates.
 */
object OpenRouterClient {

	private const val MODEL = "deepseek/deepseek-v4.1-flash-1017"
	private const val URL = "https://openrouter.ai/api/v1/chat/completions"

	private val json = "application/json".toMediaType()

	suspend fun parse(apiKey: String, text: String): ParsedEvent =
		withContext(Dispatchers.IO) {
			val system = systemPrompt()
			val body = requestJson(system, text)

			val request = Request.Builder()
				.url(URL)
				.post(body.toRequestBody(json))
				.header("Authorization", "Bearer $apiKey")
				.header("Content-Type", "application/json")
				.build()

			HttpClient.client.newCall(request).execute().use { response ->
				val payload = response.body?.string().orEmpty()
				if (!response.isSuccessful) {
					throw CalScribeException("OpenRouter ${response.code}: ${snippet(payload)}")
				}
				val content = JSONObject(payload)
					.getJSONArray("choices")
					.getJSONObject(0)
					.getJSONObject("message")
					.getString("content")
				toEvent(content)
			}
		}

	/**
	 * Converts the model's raw response into a [ParsedEvent]. Internal (not
	 * private) so the pure logic can be unit-tested without a network call.
	 */
	internal fun toEvent(content: String): ParsedEvent {
		val start = content.indexOf('{')
		val end = content.lastIndexOf('}')
		if (start < 0 || end <= start) {
			throw CalScribeException("Model returned no JSON: ${snippet(content)}")
		}
		val o = JSONObject(content.substring(start, end + 1))
		val title = o.optString("title").trim()
		if (title.isEmpty()) throw CalScribeException("That doesn't look like a calendar event")
		val date = try {
			LocalDate.parse(o.getString("date"))
		} catch (e: Exception) {
			throw CalScribeException("Model returned a bad date: ${o.optString("date")}")
		}
		val time = parseTime(o, "time")
		val endTime = parseTime(o, "endTime")
		val location = optNullableString(o, "location")
		return ParsedEvent(title, date, time, location, endTime)
	}

	private fun parseTime(o: JSONObject, key: String): LocalTime? {
		val raw = optNullableString(o, key) ?: return null
		return try {
			LocalTime.parse(raw)
		} catch (e: Exception) {
			throw CalScribeException("Model returned a bad $key: $raw")
		}
	}

	/**
	 * Reads an optional string field, treating blank values and the literal
	 * string "null" (which the model occasionally emits) as absent.
	 */
	private fun optNullableString(o: JSONObject, key: String): String? =
		o.optString(key).trim().takeIf { it.isNotBlank() && it.lowercase(Locale.ROOT) != "null" }

	private fun systemPrompt(): String {
		val now = ZonedDateTime.now()
		val date = now.toLocalDate().toString()
		// Pin the weekday to English so the prompt is stable across device locales.
		val weekday = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
		val time = now.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
		val zone = now.zone.id
		return (
			"You convert free-form event descriptions into calendar events. " +
				"Today is $date ($weekday) and the current local time is $time in time zone $zone. " +
				"Resolve relative dates (today, tomorrow, next friday, dec 5) to a concrete date; " +
				"assume the current year when none is given, and the next occurrence if that date has passed. " +
				"Respond with ONLY a JSON object, no markdown fences, with exactly these keys: " +
				"\"title\" (string, concise title-cased event name), " +
				"\"date\" (string, YYYY-MM-DD), " +
				"\"time\" (string HH:mm 24-hour, or null if no time was given), " +
				"\"endTime\" (string HH:mm 24-hour, or null; only set when the text gives an explicit end time or range, e.g. \"4 to 6 pm\" -> time 16:00, endTime 18:00), " +
				"\"location\" (string, or null if not mentioned). " +
				"If the text does not describe an event, set \"title\" to null."
			)
	}

	private fun requestJson(system: String, text: String): String {
		val messages = JSONArray()
			.put(JSONObject().put("role", "system").put("content", system))
			.put(JSONObject().put("role", "user").put("content", text))
		return JSONObject()
			.put("model", MODEL)
			.put("messages", messages)
			.toString()
	}

	private fun snippet(s: String) = s.take(200)
}
