package com.tuvin.pixelautomations.actions

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tuvin.pixelautomations.setup.I18n
import com.tuvin.pixelautomations.setup.t
import com.tuvin.pixelautomations.ui.BarsInTheme
import com.tuvin.pixelautomations.ui.CueletTheme
import com.tuvin.pixelautomations.ui.ThemeSettings

/** For whoever finds a phone that rings: one big button, also over the lock screen. In the notification it can be hard to find there. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeSettings.style)
        super.onCreate(savedInstanceState)
        setContent {
            BarsInTheme()
            val says by Ringing.says.collectAsState()
            LaunchedEffect(says) { if (says == null) finish() }
            CompositionLocalProvider(LocalLayoutDirection provides if (I18n.hebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                CueletTheme {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(24.dp)) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                            Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Rounded.RingVolume, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(says.orEmpty(), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                        }
                        Box(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.primary)
                                .clickable(role = Role.Button, onClick = Ringing::stop).heightIn(min = 96.dp).padding(16.dp),
                            Alignment.Center,
                        ) { Text(t("Stop"), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary, textAlign = TextAlign.Center) }
                    }
                }
            }
        }
    }

    /** They end an alarm on most phones. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return super.onKeyDown(keyCode, event)
        Ringing.stop()
        return true
    }
}
