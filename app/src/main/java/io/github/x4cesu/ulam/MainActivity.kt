package io.github.x4cesu.ulam

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.fragment.app.FragmentActivity
import io.github.x4cesu.ulam.kit.AppRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppRoot(container, MutableStateFlow(null), onDarkChanged = { dark ->
                // Rotating resets the color of the status bar icons, so it is set again.
                LaunchedEffect(dark, LocalConfiguration.current) {
                    val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(bars, bars)
                }
            })
        }
    }

    override fun onStart() {
        super.onStart()
        container.lock.onReturn()
        container.scope.launch {
            if (container.settings.current().started) container.updater.checkIfDue()
        }
    }

    override fun onResume() {
        super.onResume()
        container.lock.onInUse()
    }

    override fun onStop() {
        super.onStop()
        container.lock.onLeave()
    }
}
