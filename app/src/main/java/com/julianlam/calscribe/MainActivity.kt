package com.julianlam.calscribe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {

	private val vm: MainViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContent {
			MaterialTheme {
				var showSettings by remember { mutableStateOf(false) }
				if (showSettings) {
					SettingsScreen(vm = vm, onBack = { showSettings = false })
				} else {
					MainScreen(vm = vm, onSettings = { showSettings = true })
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel, onSettings: () -> Unit) {
	val ui by vm.ui.collectAsState()
	val focusRequester = remember { FocusRequester() }

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("CalScribe") },
				actions = {
					IconButton(onClick = onSettings) {
						Icon(Icons.Outlined.Settings, contentDescription = "Settings")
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
				.imePadding(),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			// Push the controls toward the bottom so the thumb doesn't stretch.
			Spacer(Modifier.weight(1f))
			OutlinedTextField(
				value = ui.eventText,
				onValueChange = vm::setText,
				modifier = Modifier
					.fillMaxWidth()
					.focusRequester(focusRequester),
				label = { Text("What's on?") },
				placeholder = { Text("e.g. dentist appointment tomorrow 2pm") },
				singleLine = true,
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
				keyboardActions = KeyboardActions(onDone = {
					if (ui.eventText.isNotBlank()) vm.parse()
				}),
			)
			LaunchedEffect(Unit) { focusRequester.requestFocus() }
			if (ui.parsing) {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
					Spacer(Modifier.width(8.dp))
					Text("Parsing…")
				}
			} else {
				Button(
					onClick = vm::parse,
					enabled = ui.eventText.isNotBlank(),
					modifier = Modifier
						.fillMaxWidth()
						.height(56.dp),
				) {
					Text("Add to calendar", style = MaterialTheme.typography.titleMedium)
				}
			}
			ui.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
			ui.error?.let {
				SelectionContainer {
					Text(it, color = MaterialTheme.colorScheme.error)
				}
			}
		}
	}

	ui.preview?.let { event ->
		AlertDialog(
			onDismissRequest = vm::dismissPreview,
			title = { Text("Preview") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
					Text(event.title, style = MaterialTheme.typography.titleMedium)
					Text(event.date.format(DATE_FMT))
					Text(
						when {
							event.isAllDay -> "All day"
							event.endTime != null ->
								"${event.time?.format(TIME_FMT)} – ${event.endTime.format(TIME_FMT)}"
						else -> event.time?.format(TIME_FMT) ?: ""
						}
					)
					event.location?.let { Text(it) }
				}
			},
			confirmButton = {
				Button(onClick = vm::confirm, enabled = !ui.pushing) {
					if (ui.pushing) {
						CircularProgressIndicator(
							modifier = Modifier.width(16.dp).height(16.dp),
							color = MaterialTheme.colorScheme.onPrimary,
						)
						Spacer(Modifier.width(8.dp))
					}
					Text("Add")
				}
			},
			dismissButton = {
				OutlinedButton(onClick = vm::dismissPreview, enabled = !ui.pushing) {
					Text("Cancel")
				}
			},
		)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
	val settings by vm.store.settings.collectAsState()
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

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Settings") },
				navigationIcon = {
					IconButton(onClick = onBack) {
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
				onValueChange = {
					key = it
					vm.saveSettings(it, email, password)
				},
				visible = showKey,
				onToggleVisible = { showKey = !showKey },
			)

			Spacer(Modifier.height(8.dp))
			Text("Fastmail", style = MaterialTheme.typography.titleSmall)
			OutlinedTextField(
				value = email,
				onValueChange = {
					email = it
					vm.saveSettings(key, it, password)
				},
				modifier = Modifier.fillMaxWidth(),
				label = { Text("Email") },
				singleLine = true,
				keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
			)
			PasswordField(
				label = "App password",
				value = password,
				onValueChange = {
					password = it
					vm.saveSettings(key, email, it)
				},
				visible = showPassword,
				onToggleVisible = { showPassword = !showPassword },
			)

			OutlinedButton(
				onClick = {
					if (loadingCalendars) return@OutlinedButton
					loadingCalendars = true
					calError = null
					calendars = null
					scope.launch {
						runCatching { vm.loadCalendars() }
							.onSuccess { list ->
								calendars = list
								// If no (valid) calendar is selected yet, default to
								// the first one the account can write to.
								if (list.none { it.href == settings.calendarHref }) {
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

@Composable
fun PasswordField(
	label: String,
	value: String,
	onValueChange: (String) -> Unit,
	visible: Boolean,
	onToggleVisible: () -> Unit,
) {
	OutlinedTextField(
		value = value,
		onValueChange = onValueChange,
		modifier = Modifier.fillMaxWidth(),
		label = { Text(label) },
		singleLine = true,
		visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
		trailingIcon = {
			IconButton(onClick = onToggleVisible) {
				Text(if (visible) "hide" else "show")
			}
		},
	)
}

@Composable
fun CalendarPicker(
	calendars: List<CalDavCalendar>,
	selected: String,
	onSelect: (String) -> Unit,
) {
	var expanded by remember { mutableStateOf(false) }
	val current = calendars.firstOrNull { it.href == selected }
	Box {
		OutlinedTextField(
			value = current?.displayName ?: "Choose a calendar",
			onValueChange = {},
			enabled = false,
			modifier = Modifier
				.fillMaxWidth()
				.clickable { expanded = true },
		)
		DropdownMenu(
			expanded = expanded,
			onDismissRequest = { expanded = false },
		) {
			calendars.forEach { cal ->
				DropdownMenuItem(
					text = {
						Text(if (cal.writable) cal.displayName else "${cal.displayName} (read-only)")
					},
					enabled = cal.writable,
					onClick = {
						onSelect(cal.href)
						expanded = false
					},
				)
			}
		}
	}
	current?.takeIf { !it.writable }?.let {
		Text(
			"The selected calendar is read-only - events cannot be added to it.",
			color = MaterialTheme.colorScheme.error,
			style = MaterialTheme.typography.bodySmall,
		)
	}
}

private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
