package dev.lc120.diag

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import dev.lc120.diag.ui.DiagScreen
import dev.lc120.diag.ui.DiagTheme

class MainActivity : ComponentActivity() {

    private val hasPermission = mutableStateOf(false)

    private val askPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasPermission.value = granted
        }

    /** For the link notification; the app works without it. */
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The tool is used in the car with the phone on the dash: keep the screen on.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        hasPermission.value = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPermission.value) askPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val adapter = getSystemService(BluetoothManager::class.java)?.adapter

        setContent {
            DiagTheme {
                DiagScreen(
                    app = application as DiagApp,
                    adapter = adapter,
                    hasPermission = hasPermission.value,
                    requestPermission = { askPermission.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                )
            }
        }
    }
}
