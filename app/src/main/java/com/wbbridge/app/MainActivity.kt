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
        // 冷启动阶段用 Launch 主题显示品牌开屏，进入 Activity 后换回正常主题。
        setTheme(R.style.Theme_WBBridge)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = AppState(applicationContext)
        setContent {
            WbTheme(accent = state.accent) {
                AppRoot(state)
            }
        }
    }
}
