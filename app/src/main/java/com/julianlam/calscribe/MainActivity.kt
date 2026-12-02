package com.julianlam.calscribe

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.julianlam.calscribe.ui.MainScreen
import com.julianlam.calscribe.ui.SettingsScreen

class MainActivity : ComponentActivity() {

	private val vm: MainViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContent {
			MaterialTheme {
				var showSettings by rememberSaveable { mutableStateOf(false) }
				if (showSettings) {
					SettingsScreen(vm = vm, onBack = { showSettings = false })
				} else {
					MainScreen(vm = vm, onSettings = { showSettings = true })
				}
			}
		}
	}
}
