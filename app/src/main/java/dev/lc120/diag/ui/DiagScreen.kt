package dev.lc120.diag.ui

import android.bluetooth.BluetoothAdapter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.car.CarText
import dev.lc120.diag.record.RecState
import dev.lc120.diag.session.LinkState
import kotlinx.coroutines.delay

/** The phone app (direction B): top bar with status and REC chip, Drive · Record · Codes · Lab · Car. */
@Composable
fun DiagScreen(
    app: DiagApp,
    adapter: BluetoothAdapter?,
    hasPermission: Boolean,
    requestPermission: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        TopBar(app)
        HorizontalDivider(color = C.hairline)
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> DriveTab(app, adapter, hasPermission, requestPermission)
                1 -> RecordTab(app)
                2 -> CodesTab(app)
                3 -> LabTab(app)
                else -> CarTab(app)
            }
        }
        BottomNav(tab) { tab = it }
    }
}

@Composable
private fun TopBar(app: DiagApp) {
    val link by app.session.link.collectAsState()
    val rec by app.recorder.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("LC120", fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Box(Modifier.padding(start = 3.dp, top = 8.dp).size(6.dp).background(C.orange, CircleShape))
        val reconnecting = rec is RecState.Recording && link is LinkState.Failed
        Text(
            CarText.status(link, reconnecting),
            color = if (reconnecting) C.warnFg else when (link) {
                is LinkState.Ready -> C.onlineFg
                is LinkState.Failed -> C.critFg
                is LinkState.Busy -> C.muted
                LinkState.Disconnected -> C.subtle
            },
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 14.dp),
        )
        (rec as? RecState.Recording)?.let { RecChip(CarText.elapsed(now - it.startMs)) }
    }
}

@Composable
fun RecChip(time: String) {
    Row(
        Modifier.background(C.recBg, RoundedCornerShape(12.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(C.orange, CircleShape))
        Text(time, fontFamily = Mono, color = C.orangeText, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun BottomNav(selected: Int, onSelect: (Int) -> Unit) {
    HorizontalDivider(color = C.hairline)
    Row(Modifier.fillMaxWidth().height(56.dp).background(C.raised), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("Drive", "Record", "Codes", "Lab", "Car").forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).fillMaxSize().clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        label,
                        color = if (i == selected) C.orangeText else C.subtle,
                        fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    )
                    Box(
                        Modifier.padding(top = 4.dp).width(18.dp).height(2.dp)
                            .background(if (i == selected) C.orange else C.raised),
                    )
                }
            }
        }
    }
}
