package com.julianlam.calscribe.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.julianlam.calscribe.network.CalDavCalendar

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
				Icon(
					imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
					contentDescription = if (visible) "Show password" else "Hide password",
				)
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
	Column {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				// The tap must land on the Box, not the field: a readOnly
				// text field is still focusable and its internal gesture
				// detector swallows the tap, so a clickable on its modifier
				// never fires. A disabled field doesn't consume pointer
				// events; explicit colors keep it from looking greyed out.
				.clickable { expanded = true },
		) {
			OutlinedTextField(
				value = current?.displayName ?: "Choose a calendar",
				onValueChange = {},
				enabled = false,
				modifier = Modifier.fillMaxWidth(),
				colors = OutlinedTextFieldDefaults.colors(
					disabledTextColor = MaterialTheme.colorScheme.onSurface,
					disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
					disabledBorderColor = MaterialTheme.colorScheme.outline,
					disabledContainerColor = Color.Transparent,
				),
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
}
