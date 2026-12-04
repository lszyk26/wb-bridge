package com.wbbridge.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wbbridge.app.ui.AppRoot
import com.wbbridge.app.ui.AppState
import com.wbbridge.app.ui.WbTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = AppState(applicationContext)
        setContent {
            WbTheme {
                AppRoot(state)
            }
        }
    }
}
