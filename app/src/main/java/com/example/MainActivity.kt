package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.OrganizerScreen
import com.example.ui.theme.EasyFileOrganizerTheme
import com.example.viewmodel.OrganizerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val organizerViewModel: OrganizerViewModel = viewModel()
            val uiState by organizerViewModel.uiState.collectAsStateWithLifecycle()
            EasyFileOrganizerTheme(darkTheme = uiState.isDarkMode) {
                OrganizerScreen(viewModel = organizerViewModel)
            }
        }
    }
}
