package dev.lc120.diag.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.record.RecState
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollMode
import dev.lc120.diag.session.Reading
import dev.lc120.diag.session.Session
import dev.lc120.diag.toyota.Pids
import kotlinx.coroutines.delay
import java.util.Locale

/** The test-tool parts: every live value, raw decoding, and the terminal. */
@Composable
fun LabTab(app: DiagApp) {
    val session = app.session
    val link by session.link.collectAsState()
    val rec by app.recorder.state.collectAsState()
    val logFile by session.logFile.collectAsState()
    var sub by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeButton("Live", sub == 0, true) { sub = 0 }
            ModeButton("Terminal", sub == 1, true) { sub = 1 }
        }
        logFile?.let {
            Text("Log: ${it.absolutePath}", fontSize = 11.sp, color = C.subtle, modifier = Modifier.padding(horizontal = 12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (sub == 0) LiveSection(session, link, rec is RecState.Recording) else TerminalSection(session)
        }
    }
}

@Composable
private fun LiveSection(session: Session, link: LinkState, recording: Boolean) {
    val readings by session.readings.collectAsState()
    val poll by session.poll.collectAsState()
    var markText by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val ready = link is LinkState.Ready

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeButton("Live", poll == PollMode.LIVE, ready) { session.startPolling(PollMode.LIVE) }
            ModeButton("Raw (decode)", poll == PollMode.RAW, ready) { session.startPolling(PollMode.RAW) }
            ModeButton("Stop", false, poll != PollMode.OFF && !recording) { session.stopPolling() }
        }
        if (recording) {
            Text("Recording a drive: polling can't be stopped.", color = C.orangeText, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (poll == PollMode.DASH || poll == PollMode.DETAILS) {
            Text(
                "Polling the dashboard values (${poll.name.lowercase()})",
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = markText,
                onValueChange = { markText = it },
                label = { Text("Note for the log, e.g. A/C on") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { session.mark(markText.ifBlank { "mark" }); markText = "" }, enabled = ready) {
                Text("Mark")
            }
        }
        Spacer(Modifier.height(8.dp))
        val shown = (if (poll == PollMode.RAW) Pids.RAW else Pids.LIVE).mapNotNull { readings[it.id] }
        if (shown.isEmpty()) {
            Text(
                if (ready) "Press Live to start reading." else "Connect first (Drive tab).",
                modifier = Modifier.padding(8.dp),
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(shown, key = { it.pid.id }) { r -> ReadingRow(r, now) }
        }
    }
}

@Composable
private fun ModeButton(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick, enabled = enabled) { Text(label) }
    else OutlinedButton(onClick = onClick, enabled = enabled) { Text(label) }
}

@Composable
private fun ReadingRow(r: Reading, now: Long) {
    val stale = now - r.timeMs > 3_000
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    r.pid.name + if (r.pid.verified) "" else " ❓",
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "${r.pid.request}: ${r.raw}",
                    fontFamily = Mono,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Text(
                r.value?.let { String.format(Locale.US, "%.${r.pid.decimals}f %s", it, r.pid.unit).trim() } ?: "—",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (stale) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TerminalSection(session: Session) {
    val lines by session.terminal.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.size - 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text(
            "Stop polling under Live for clean results. Commands that change the ECU are blocked.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            items(lines) { l ->
                Text(
                    (if (l.outgoing) "> " else "") + l.text,
                    fontFamily = Mono,
                    fontSize = 13.sp,
                    color = if (l.outgoing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ATRV", "ATDP", "2100", "21C1", "21DF").forEach { cmd ->
                OutlinedButton(onClick = { session.sendTerminal(cmd) }) { Text(cmd, fontSize = 11.sp) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Command") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { session.sendTerminal(input); input = "" }) { Text("Send") }
            Spacer(Modifier.width(4.dp))
            OutlinedButton(onClick = session::clearTerminal) { Text("Clear") }
        }
    }
}
