package com.julianlam.calscribe

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.julianlam.calscribe.data.ParsedEvent
import com.julianlam.calscribe.data.SettingsStore
import com.julianlam.calscribe.network.CalDavCalendar
import com.julianlam.calscribe.network.CalDavClient
import com.julianlam.calscribe.network.CalDavException
import com.julianlam.calscribe.network.OpenRouterClient

data class UiState(
	val eventText: String = "",
	val parsing: Boolean = false,
	val preview: ParsedEvent? = null,
	val pushing: Boolean = false,
	val message: String? = null,
	val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

	val store = SettingsStore(app)

	private val _ui = MutableStateFlow(UiState())
	val ui: StateFlow<UiState> = _ui.asStateFlow()

	fun setText(text: String) = _ui.update { it.copy(eventText = text, error = null) }

	fun parse() {
		val text = _ui.value.eventText.trim()
		if (text.isEmpty()) return
		val s = store.settings.value
		if (s.openRouterKey.isBlank()) {
			_ui.update { it.copy(error = "Set your OpenRouter key in settings") }
			return
		}
		_ui.update { it.copy(parsing = true, error = null, message = null) }
		viewModelScope.launch {
			try {
				val event = OpenRouterClient.parse(s.openRouterKey, text)
				_ui.update { it.copy(parsing = false, preview = event) }
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				_ui.update { it.copy(parsing = false, error = e.message ?: "Parse failed") }
			}
		}
	}

	fun dismissPreview() = _ui.update { it.copy(preview = null) }

	fun confirm() {
		val event = _ui.value.preview ?: return
		val s = store.settings.value
		if (s.fastmailEmail.isBlank() || s.fastmailPassword.isBlank()) {
			_ui.update { it.copy(error = "Set your Fastmail details in settings") }
			return
		}
		if (s.calendarHref.isBlank()) {
			_ui.update { it.copy(error = "Pick a calendar in settings") }
			return
		}
		_ui.update { it.copy(pushing = true, error = null, message = null) }
		viewModelScope.launch {
			try {
				CalDavClient(s.fastmailEmail, s.fastmailPassword).createEvent(s.calendarHref, event)
				_ui.update {
					it.copy(
						pushing = false,
						preview = null,
						eventText = "",
						message = "Added “${event.title}” to your calendar",
					)
				}
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				_ui.update { it.copy(pushing = false, error = e.message ?: "CalDAV failed") }
			}
		}
	}

	// --- Settings screen actions ---

	fun saveSettings(
		openRouterKey: String,
		fastmailEmail: String,
		fastmailPassword: String,
	) {
		val old = store.settings.value
		store.update {
			it.copy(
				openRouterKey = openRouterKey.trim(),
				fastmailEmail = fastmailEmail.trim(),
				fastmailPassword = fastmailPassword.trim(),
				// A calendar href belongs to the account it was listed from;
				// a changed email would PUT with new credentials against the
				// old account's calendar and get a confusing 403/404.
				calendarHref = if (fastmailEmail.trim() == old.fastmailEmail) {
					it.calendarHref
				} else {
					""
				},
			)
		}
	}

	fun selectCalendar(href: String) = store.update { it.copy(calendarHref = href) }

	suspend fun loadCalendars(): List<CalDavCalendar> {
		val s = store.settings.value
		if (s.fastmailEmail.isBlank() || s.fastmailPassword.isBlank()) {
			throw CalDavException("Enter your Fastmail email and app password first")
		}
		return CalDavClient(s.fastmailEmail, s.fastmailPassword).listCalendars()
	}
}
