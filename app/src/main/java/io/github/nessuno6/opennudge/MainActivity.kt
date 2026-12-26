package io.github.nessuno6.opennudge

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.nessuno6.opennudge.core.NudgeRepository
import io.github.nessuno6.opennudge.ui.OpenNudgeApp
import io.github.nessuno6.opennudge.ui.oneui.OneUiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureHighRefreshRate()
        NudgeRepository.init(this)
        setContent {
            OneUiTheme {
                OpenNudgeApp()
            }
        }
    }

    private fun configureHighRefreshRate() {
        runCatching {
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null
            val best = disp?.supportedModes?.maxByOrNull { it.refreshRate }
            if (best != null) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = best.modeId
                    preferredRefreshRate = best.refreshRate
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.frameRateBoostOnTouchEnabled = true
            }
        }
    }
}
