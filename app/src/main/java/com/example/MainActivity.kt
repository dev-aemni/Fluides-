package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.FluidesScreen
import com.example.ui.FluidesViewModel
import com.example.ui.theme.FluidesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FluidesTheme {
                val vm: FluidesViewModel = viewModel()
                FluidesScreen(viewModel = vm)
            }
        }
    }
}
