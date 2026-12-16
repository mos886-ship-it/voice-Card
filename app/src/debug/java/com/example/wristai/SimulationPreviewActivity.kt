package com.example.wristai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Modifier
import com.example.wristai.ui.AddFriendDialog
import com.example.wristai.ui.theme.AppTheme
import com.example.wristai.ui.theme.WristAI_ProjectTheme

/** No MainActivity network lifecycle; available only in the isolated debug simulation. */
class SimulationPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.APPLICATION_ID.endsWith(".simulation")) { finish(); return }
        setContent { WristAI_ProjectTheme(AppTheme.mode) {
            if (intent.getBooleanExtra("map", false)) {
                val now = androidx.compose.runtime.remember { System.currentTimeMillis() }
                var stopped by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                val points = (0..5).filter { !stopped || it != 0 }.map { i ->
                    com.example.voiceai.talkcore.LiveMapPoint("p$i",listOf("我","合成乙","合成丙","合成丁","合成戊","合成己")[i],25.0+i*0.006,121.0+(i%3)*0.01,now-if(i==1)60000 else 0,now+3600000)
                }
                androidx.compose.material3.Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    com.example.wristai.ui.GroupLiveMap(points,!stopped,{
                        stopped=true; getSharedPreferences("location_simulation",0).edit().putBoolean("mapStopped",true).commit()
                    },{ finish() })
                }
            }
            else if(intent.getBooleanExtra("duration",false)) {
                var selected by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.example.voiceai.talkcore.LocationDuration.FIFTEEN_MINUTES) }
                androidx.compose.material3.AlertDialog(onDismissRequest={ finish() }, title={ androidx.compose.material3.Text("連續分享時間") }, text={
                    com.example.wristai.ui.LocationDurationPicker(selected) {
                        selected=it; getSharedPreferences("location_simulation",0).edit().putString("duration",it.name).commit()
                    }
                },confirmButton={ androidx.compose.material3.TextButton({finish()}) { androidx.compose.material3.Text("返回") } })
            }
            else if (intent.getBooleanExtra("location", false)) com.example.wristai.ui.LocationShareDialog(
                onDismiss = { finish() }, onSend = { fix ->
                    getSharedPreferences("location_simulation", 0).edit().putString("selected", fix.toJson()).commit()
                    true
                }, onLive = {})
            else if (intent.getBooleanExtra("user", false)) com.example.wristai.ui.UserScreen { finish() }
            else AddFriendDialog { finish() }
        } }
    }
}
