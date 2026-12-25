package com.samtuberr.autoeq

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var settings: Settings
    private var hasMediaAccess by mutableStateOf(false)

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT) // the app is always dark
        enableEdgeToEdge(bars, bars)
        settings = Settings(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Scaffold { insets ->
                    Column(
                        Modifier.padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) { Screen() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasMediaAccess = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, MediaAccessService::class.java))
        // Recover if the system killed the service.
        if (settings.running && !EqState.serviceRunning) EqService.start(this)
    }

    private fun setRunning(on: Boolean) {
        settings.running = on
        if (on) {
            if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            EqService.start(this)
        } else {
            EqService.stop(this)
        }
    }

    @Composable
    private fun Screen() {
        Text("Auto EQ", style = MaterialTheme.typography.headlineMedium)

        Card {
            Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
                SwitchRow("Automatic equalizer", EqState.serviceRunning, ::setRunning)
                Text("Now: ${EqState.context?.title ?: "no audio"}")
                Text("Equalizer: ${EqState.effect}", style = MaterialTheme.typography.bodySmall)
            }
        }

        if (!hasMediaAccess) {
            Card {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Text("Recognise Spotify")
                    Text(
                        "Android shares which app is playing only with apps that have notification " +
                            "access. Auto EQ does not read your notifications. If the switch is " +
                            "greyed out, open App info for Auto EQ, tap the menu, and choose " +
                            "\"Allow restricted settings\".",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button({ startActivity(Intent(ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                        Text("Grant access")
                    }
                }
            }
        }

        SoundContext.entries.forEach { CurveCard(it) }

        Card {
            Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                var perSession by remember { mutableStateOf(settings.perSession) }
                SwitchRow("Per-app mode", perSession) { perSession = it; settings.perSession = it }
                Text(
                    "Turn this on only if the equalizer makes no difference. It works with players " +
                        "that announce themselves to equalizer apps.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Text("Activity", style = MaterialTheme.typography.titleMedium)
        EqState.log.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    @Composable
    private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked, onChange, Modifier.semantics { contentDescription = label })
        }
    }

    @Composable
    private fun CurveCard(context: SoundContext) {
        var curve by remember { mutableStateOf(settings.curve(context)) }
        fun update(next: Curve) {
            curve = next
            settings.setCurve(context, next)
        }
        Card {
            Column(Modifier.padding(16.dp)) {
                SwitchRow(context.title, curve.enabled) { update(curve.copy(enabled = it)) }
                if (context == SoundContext.CALL) {
                    Text(
                        "Switches when a call starts. Most phones do not let apps change the " +
                            "caller's voice itself.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (curve.enabled) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        Arrangement.spacedBy(8.dp),
                    ) {
                        PRESETS.forEach { (name, gains) ->
                            AssistChip({ update(curve.copy(gains = gains)) }, { Text(name) })
                        }
                    }
                    BAND_CENTERS.forEachIndexed { i, hz ->
                        val label = if (hz >= 1000) "${(hz / 100).roundToInt() / 10f} kHz" else "${hz.toInt()} Hz"
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = curve.gains[i],
                                onValueChange = { v ->
                                    val rounded = v.roundToInt().toFloat()
                                    if (rounded != curve.gains[i]) {
                                        update(curve.copy(gains = curve.gains.toMutableList().also { it[i] = rounded }))
                                    }
                                },
                                valueRange = -MAX_GAIN_DB..MAX_GAIN_DB,
                                modifier = Modifier.weight(1f).semantics { contentDescription = "${context.title} $label" },
                            )
                            Text("${curve.gains[i].toInt()} dB", Modifier.width(56.dp).padding(start = 8.dp),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
