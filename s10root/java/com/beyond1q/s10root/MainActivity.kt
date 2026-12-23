package com.beyond1q.s10root

import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.AndroidViewModel

class S10RootViewModel(application: Application) : AndroidViewModel(application) {
    val controller = RootController(application).also { it.start() }

    override fun onCleared() {
        controller.shutdown()
    }
}

class MainActivity : ComponentActivity() {
    private val viewModel: S10RootViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = viewModel.controller
        setContent {
            S10RootTheme {
                S10RootApp(controller)
            }
            LaunchedEffect(controller.keepScreenOn) {
                if (controller.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.controller.onResume()
    }
}
