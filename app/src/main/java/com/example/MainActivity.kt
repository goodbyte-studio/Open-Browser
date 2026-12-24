package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.theme.OpenBrowserTheme
import com.example.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {

    private val browserViewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by browserViewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = resolveDarkTheme(state.appThemeMode)
            OpenBrowserTheme(darkTheme = darkTheme) {
                BrowserScreen(
                    viewModel = browserViewModel,
                    savedInstanceState = savedInstanceState,
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        browserViewModel.saveEngineState(outState)
    }
}
