package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.OrganizerScreen
import com.example.ui.theme.EasyFileOrganizerTheme
import com.example.viewmodel.OrganizerViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EasyFileOrganizerTheme {
                val organizerViewModel: OrganizerViewModel = viewModel()
                OrganizerScreen(viewModel = organizerViewModel)
            }
        }
    }
}
