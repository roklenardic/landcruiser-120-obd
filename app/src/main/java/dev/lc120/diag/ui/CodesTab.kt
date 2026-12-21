package dev.lc120.diag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.dtc.CodeText
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import kotlinx.coroutines.launch

/** Phone tab: read the engine ECU's trouble codes (read-only, never cleared). */
@Composable
fun CodesTab(app: DiagApp) {
    val session = app.session
    val link by session.link.collectAsState()
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(app.lastDtcReport) }
    var reading by remember { mutableStateOf(false) }
    val connected = link is LinkState.Ready
    val shape = RoundedCornerShape(12.dp)

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                reading = true
                scope.launch {
                    val before = session.poll.value
                    session.stopPolling()
                    session.readTroubleCodes()?.let { app.lastDtcReport = it; report = it }
                    if (before != PollMode.OFF) session.startPolling(before)
                    reading = false
                }
            },
            enabled = connected && !reading,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp),
            shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = C.orange, contentColor = C.surface),
        ) { Text(if (reading) "Reading…" else "Read trouble codes", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        if (!app.dtcDescriptions.available) {
            Text("This build has no description list: codes show with their family only.", color = C.subtle, fontSize = 12.sp)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CodeText.lines(report, connected, app.dtcDescriptions)) { (title, text) ->
                Column(Modifier.fillMaxWidth().background(C.raised, shape).border(1.dp, C.hairline, shape).padding(12.dp)) {
                    Text(title, fontFamily = Mono, fontWeight = FontWeight.Bold)
                    if (text.isNotEmpty()) Text(text, color = C.muted, fontSize = 13.sp)
                }
            }
        }
    }
}
