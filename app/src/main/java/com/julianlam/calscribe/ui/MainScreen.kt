package com.julianlam.calscribe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.julianlam.calscribe.MainViewModel
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel, onSettings: () -> Unit) {
	val ui by vm.ui.collectAsState()
	val settings by vm.store.settings.collectAsState()
	val focusRequester = remember { FocusRequester() }

	// Re-runs on app start and whenever the credentials or the selected
	// calendar change (e.g. after coming back from settings), so the picker
	// and the next-24h preview always match the account.
	LaunchedEffect(settings.fastmailEmail, settings.fastmailPassword, settings.calendarHref) {
		vm.refreshCalendars()
		vm.refreshEvents()
	}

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
				.imePadding()
				.verticalScroll(rememberScrollState()),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			// Fill the space above the controls (which stay bottom-anchored
			// so the thumb doesn't stretch) with the next-24h events, or the
			// app icon when there are none.
			Box(
				modifier = Modifier
					.weight(1f)
					.fillMaxWidth(),
				contentAlignment = Alignment.Center,
			) {
				val upcoming = ui.upcoming
				if (upcoming.isNullOrEmpty()) {
					CalendarMark(modifier = Modifier.size(180.dp))
				} else {
					Column(
						modifier = Modifier.fillMaxWidth(),
						verticalArrangement = Arrangement.spacedBy(6.dp),
					) {
						Text(
							"Next 24 hours",
							style = MaterialTheme.typography.labelLarge,
							color = MaterialTheme.colorScheme.primary,
						)
						upcoming.forEach { ev ->
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Text(
									if (ev.allDay) "All day" else ev.start.format(EV_TIME_FMT),
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.primary,
									modifier = Modifier.width(96.dp),
								)
								Text(
									ev.title,
									style = MaterialTheme.typography.bodyMedium,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier.weight(1f),
								)
							}
						}
					}
				}
			}
			when {
				ui.loadingCalendars -> Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.width(20.dp).height(20.dp))
					Spacer(Modifier.width(8.dp))
					Text("Loading calendars…")
				}

				ui.calError != null -> Text(
					ui.calError!!,
					color = MaterialTheme.colorScheme.error,
					style = MaterialTheme.typography.bodySmall,
				)

				else -> ui.calendars?.takeIf { it.isNotEmpty() }?.let { list ->
					CalendarPicker(
						calendars = list.filter { it.writable },
						selected = settings.calendarHref,
						onSelect = vm::selectCalendar,
					)
				}
			}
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

// Locale.ENGLISH (not ROOT): the CLDR root locale has no language and its
// month names are literally "M01"-"M12".
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH)
private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val EV_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE h:mm a", Locale.ENGLISH)
