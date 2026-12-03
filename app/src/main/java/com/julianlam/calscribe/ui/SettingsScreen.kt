package com.julianlam.calscribe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.julianlam.calscribe.MainViewModel
import com.julianlam.calscribe.network.CalDavCalendar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
	val settings by vm.store.settings.collectAsState()
	// Local working copies; committed to prefs on explicit actions
	// (Load calendars / back) rather than on every keystroke.
	var key by remember { mutableStateOf(settings.openRouterKey) }
	var email by remember { mutableStateOf(settings.fastmailEmail) }
	var password by remember { mutableStateOf(settings.fastmailPassword) }
	var showKey by remember { mutableStateOf(false) }
	var showPassword by remember { mutableStateOf(false) }
	var calendars by remember { mutableStateOf<List<CalDavCalendar>?>(null) }
	var loadingCalendars by remember { mutableStateOf(false) }
	var calError by remember { mutableStateOf<String?>(null) }
	val scope = rememberCoroutineScope()

	LaunchedEffect(Unit) {
		// keep local fields in sync if settings changed elsewhere
		key = settings.openRouterKey
		email = settings.fastmailEmail
		password = settings.fastmailPassword
	}

	// System back button returns to the main screen (and saves),
	// instead of exiting the app.
	BackHandler {
		vm.saveSettings(key, email, password)
		onBack()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Settings") },
				navigationIcon = {
					IconButton(onClick = {
						vm.saveSettings(key, email, password)
						onBack()
					}) {
						Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
					}
				},
			)
		},
	) { padding ->
		Column(
			modifier = Modifier
				.padding(padding)
				.padding(16.dp)
				.fillMaxSize()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Text("OpenRouter", style = MaterialTheme.typography.titleSmall)
			PasswordField(
				label = "API key",
				value = key,
				onValueChange = { key = it },
				visible = showKey,
				onToggleVisible = { showKey = !showKey },
			)

			Spacer(Modifier.height(8.dp))
			Text("Fastmail", style = MaterialTheme.typography.titleSmall)
			OutlinedTextField(
				value = email,
				onValueChange = { email = it },
				modifier = Modifier.fillMaxWidth(),
				label = { Text("Email") },
				singleLine = true,
				keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
			)
			PasswordField(
				label = "App password",
				value = password,
				onValueChange = { password = it },
				visible = showPassword,
				onToggleVisible = { showPassword = !showPassword },
			)

			OutlinedButton(
				onClick = {
					if (loadingCalendars) return@OutlinedButton
					vm.saveSettings(key, email, password)
					loadingCalendars = true
					calError = null
					calendars = null
					scope.launch {
						runCatching { vm.loadCalendars() }
							.onSuccess { list ->
								calendars = list
								// If no (valid) calendar is selected yet, default to
								// the first one the account can write to.
								if (list.none { it.href == vm.store.settings.value.calendarHref }) {
									list.firstOrNull { it.writable }?.let { vm.selectCalendar(it.href) }
								}
							}
							.onFailure { calError = it.message ?: "Failed to load calendars" }
						loadingCalendars = false
					}
				},
				enabled = !loadingCalendars,
			) {
				Text(if (loadingCalendars) "Loading…" else "Load calendars")
			}
			calError?.let {
				SelectionContainer {
					Text(it, color = MaterialTheme.colorScheme.error)
				}
			}

			calendars?.let { list ->
				if (list.isEmpty()) {
					Text("No calendars found", color = MaterialTheme.colorScheme.error)
				} else {
					Text("Default calendar", style = MaterialTheme.typography.titleSmall)
					CalendarPicker(
						calendars = list,
						selected = settings.calendarHref,
						onSelect = vm::selectCalendar,
					)
				}
			}
		}
	}
}
