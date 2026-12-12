package com.example.wristai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.wristai.ui.AddFriendDialog
import com.example.wristai.ui.theme.AppTheme
import com.example.wristai.ui.theme.WristAI_ProjectTheme

/** No MainActivity network lifecycle; available only in the isolated debug simulation. */
class SimulationPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.APPLICATION_ID.endsWith(".simulation")) { finish(); return }
        setContent { WristAI_ProjectTheme(AppTheme.mode) {
            if (intent.getBooleanExtra("location", false)) com.example.wristai.ui.LocationShareDialog(
                onDismiss = { finish() }, onSend = { fix ->
                    getSharedPreferences("location_simulation", 0).edit().putString("selected", fix.toJson()).commit()
                    true
                }, onLive = {})
            else if (intent.getBooleanExtra("user", false)) com.example.wristai.ui.UserScreen { finish() }
            else AddFriendDialog { finish() }
        } }
    }
}
