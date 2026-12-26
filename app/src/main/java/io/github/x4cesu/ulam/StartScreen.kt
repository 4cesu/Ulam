package io.github.x4cesu.ulam

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.x4cesu.ulam.kit.*

@Composable
fun StartScreen() {
    val app = LocalApp.current
    var restoring by rememberSaveable { mutableStateOf(false) }
    BackHandler(restoring) { restoring = false }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 480.dp)) {
            if (restoring) {
                ScreenTitle("Restore a backup", onBack = { restoring = false })
                RestoreSteps()
                return@Column
            }
            Image(painterResource(R.drawable.logo), null, Modifier.size(88.dp))
            Text("What can I cook with what I have?", Modifier.padding(top = 20.dp, bottom = 12.dp), style = type.headlineMedium)
            Text("Tell ${Brand.NAME} what is in your kitchen. It shows Filipino dishes you can cook now, what is missing for the others, and about what they cost.")
            Text("No account needed. Everything stays on this device.", Modifier.padding(vertical = 12.dp), color = colors.soft)
            MainButton("Start", Modifier.fillMaxWidth().padding(top = 20.dp)) {
                app.change { app.container.settings.update { it.copy(started = true) } }
            }
            QuietButton("I have a backup", Modifier.fillMaxWidth().padding(top = 10.dp)) { restoring = true }
        }
    }
}
