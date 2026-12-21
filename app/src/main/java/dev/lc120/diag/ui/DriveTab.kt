package dev.lc120.diag.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.car.CarText
import dev.lc120.diag.dashboard.DashboardModel
import dev.lc120.diag.dashboard.Gauge
import dev.lc120.diag.dashboard.Severity
import dev.lc120.diag.record.RecState
import dev.lc120.diag.session.LinkState
import kotlinx.coroutines.delay

private val tileShape = RoundedCornerShape(12.dp)

/** Direction B: quiet grey tiles with a trend line; colour only for a real warning. */
@SuppressLint("MissingPermission")
@Composable
fun DriveTab(app: DiagApp, adapter: BluetoothAdapter?, hasPermission: Boolean, requestPermission: () -> Unit) {
    val session = app.session
    val link by session.link.collectAsState()
    val readings by session.readings.collectAsState()
    val rec by app.recorder.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }

    when {
        link is LinkState.Ready || (link is LinkState.Failed && rec is RecState.Recording) -> {
            val d = DashboardModel.build(readings, now)
            Column(Modifier.fillMaxSize()) {
                if (link is LinkState.Failed) {
                    Text(
                        "Dongle lost: reconnecting every 5 s. The recording continues.",
                        color = C.warnFg,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(d.boost, d.rpm, d.coolant, d.intake, d.battery, d.rail), key = { it.label }) { g ->
                        GaugeTile(g, app, now)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { app.recorder.mark() }, modifier = Modifier.weight(1f)) { Text("Mark") }
                    OutlinedButton(onClick = session::disconnect, modifier = Modifier.weight(1f)) { Text("Disconnect") }
                }
            }
        }
        link is LinkState.Busy -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text((link as LinkState.Busy).step, color = C.muted)
            OutlinedButton(onClick = session::disconnect) { Text("Cancel") }
        }
        else -> ConnectCard(app, adapter, hasPermission, requestPermission, link)
    }
}

@Composable
private fun GaugeTile(g: Gauge, app: DiagApp, now: Long) {
    val (bg, border, fg, line) = C.tile(g.severity, g.stale)
    Row(
        Modifier.fillMaxWidth()
            .background(bg, tileShape)
            .border(1.dp, border, tileShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val sev = if (g.stale) Severity.NORMAL else g.severity
            Text(
                CarText.gaugeLabel(g.label, sev),
                color = if (sev == Severity.NORMAL) C.subtle else fg,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(g.text, fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = fg)
                Spacer(Modifier.width(6.dp))
                Text(g.unit, fontSize = 13.sp, color = C.subtle, modifier = Modifier.padding(bottom = 5.dp))
            }
        }
        TrendLine(app.trends.points(g.label, now), now, 60_000, line, Modifier.width(110.dp).height(36.dp))
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun ConnectCard(
    app: DiagApp,
    adapter: BluetoothAdapter?,
    hasPermission: Boolean,
    requestPermission: () -> Unit,
    link: LinkState,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (link is LinkState.Failed) Text(link.reason, color = C.critFg)
        when {
            adapter == null -> Text("This phone has no Bluetooth.")
            !hasPermission -> {
                Text("The app needs the Nearby devices (Bluetooth) permission to talk to the dongle.")
                Button(onClick = requestPermission) { Text("Allow Bluetooth") }
            }
            !adapter.isEnabled -> Text("Turn Bluetooth on, then come back to this tab.")
            else -> {
                Text("Tap the Vgate to connect (pair it in Android's Bluetooth settings first).", color = C.muted)
                val devices: List<BluetoothDevice> = remember(link) {
                    adapter.bondedDevices.orEmpty().sortedBy { it.name ?: "" }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(devices, key = { it.address }) { d ->
                        Row(
                            Modifier.fillMaxWidth()
                                .background(C.raised, tileShape)
                                .border(1.dp, C.hairline, tileShape)
                                .clickable { app.session.connect(adapter, d) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(d.name ?: "(no name)", fontWeight = FontWeight.Bold)
                                Text(d.address, fontFamily = Mono, fontSize = 12.sp, color = C.subtle)
                            }
                            Text("Connect", color = C.orangeText, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(4.dp))
    }
}
