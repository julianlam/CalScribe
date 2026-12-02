package com.julianlam.calscribe.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
	val openRouterKey: String = "",
	val fastmailEmail: String = "",
	val fastmailPassword: String = "",
	/** Href of the selected CalDAV calendar (e.g. /dav/user@example.com/personal) */
	val calendarHref: String = "",
)

/**
 * SharedPreferences-backed store for the OpenRouter key, Fastmail
 * credentials, and the selected calendar. Emits a [StateFlow] the UI collects.
 * Plaintext on purpose — this is a personal dev app.
 */
class SettingsStore(context: Context) {

	private val prefs: SharedPreferences =
		context.getSharedPreferences("calscribe", Context.MODE_PRIVATE)

	private val _settings = MutableStateFlow(load())
	val settings: StateFlow<Settings> = _settings.asStateFlow()

	fun update(transform: (Settings) -> Settings) {
		val next = transform(_settings.value)
		_settings.value = next
		prefs.edit()
			.putString(KEY_OR_KEY, next.openRouterKey)
			.putString(KEY_EMAIL, next.fastmailEmail)
			.putString(KEY_PASSWORD, next.fastmailPassword)
			.putString(KEY_CALENDAR, next.calendarHref)
			.apply()
	}

	private fun load() = Settings(
		openRouterKey = prefs.getString(KEY_OR_KEY, "").orEmpty(),
		fastmailEmail = prefs.getString(KEY_EMAIL, "").orEmpty(),
		fastmailPassword = prefs.getString(KEY_PASSWORD, "").orEmpty(),
		calendarHref = prefs.getString(KEY_CALENDAR, "").orEmpty(),
	)

	private companion object {
		const val KEY_OR_KEY = "openrouter_key"
		const val KEY_EMAIL = "fastmail_email"
		const val KEY_PASSWORD = "fastmail_password"
		const val KEY_CALENDAR = "calendar_href"
	}
}
