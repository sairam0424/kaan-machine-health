package app.kaan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import app.kaan.ui.CheckingScreen
import app.kaan.ui.LabScreen
import app.kaan.ui.MachineListScreen
import app.kaan.ui.MachineScreen
import app.kaan.ui.ResultScreen

class MainActivity : ComponentActivity() {
    private val controller: AppController
        get() = (application as KaanApp).controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        KaanRoot(controller)
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // The accelerometer delivers nothing to a background app, so a running recording would be silent.
        controller.onActivityStopped()
    }
}

@Composable
fun KaanRoot(c: AppController) {
    val view = LocalView.current
    val recording = c.screen is Screen.Checking || c.lab is LabUi.Recording
    // The screen stays on while recording, because sensors stop when the phone locks.
    DisposableEffect(recording) {
        view.keepScreenOn = recording
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = c.screen != Screen.MachineList) {
        when (val s = c.screen) {
            is Screen.Checking -> c.cancelScan()
            is Screen.MachineDetail -> c.open(Screen.MachineList)
            is Screen.Result -> c.open(Screen.MachineDetail(s.id))
            Screen.Lab -> if (c.lab is LabUi.Recording) c.cancelScan() else c.open(Screen.MachineList)
            Screen.MachineList -> Unit
        }
    }

    when (val s = c.screen) {
        Screen.MachineList -> MachineListScreen(c)
        is Screen.MachineDetail -> MachineScreen(c, s.id)
        is Screen.Checking -> CheckingScreen(c, s.id, s.phase)
        is Screen.Result -> ResultScreen(c, s.id, s.result)
        Screen.Lab -> LabScreen(c)
    }

    // A failed save or delete must be seen, whichever screen the user is on.
    c.notice?.let { message ->
        AlertDialog(
            onDismissRequest = c::dismissNotice,
            text = { Text(message) },
            confirmButton = { TextButton(onClick = c::dismissNotice) { Text("OK") } },
        )
    }
}
