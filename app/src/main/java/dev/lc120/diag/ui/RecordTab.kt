package dev.lc120.diag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.car.CarText
import dev.lc120.diag.record.Drive
import dev.lc120.diag.record.EndReason
import dev.lc120.diag.record.RecState
import dev.lc120.diag.record.Recording
import dev.lc120.diag.record.shareIntent
import dev.lc120.diag.session.LinkState
import dev.lc120.diag.session.PollPlans
import dev.lc120.diag.toyota.Pid
import dev.lc120.diag.toyota.Pids
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Choose the values, start/stop a drive recording, and share past drives. */
@Composable
fun RecordTab(app: DiagApp) {
    val recorder = app.recorder
    val settings = app.recordSettings
    val context = LocalContext.current
    val state by recorder.state.collectAsState()
    val drives by recorder.drives.collectAsState()
    val link by app.session.link.collectAsState()
    var selected by remember { mutableStateOf(settings.selected) }
    var auto by remember { mutableStateOf(settings.autoRecord) }
    var showRaw by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Drive?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    fun toggle(pid: Pid) {
        selected = if (pid.id in selected) selected - pid.id else selected + pid.id
        settings.selected = selected
    }

    val recording = state as? RecState.Recording
    val plan = PollPlans.DASH.withExtra(Recording.columns(selected), Recording.WATCH)
    val dashPeriod = plan.periodSeconds(Pids.COOLANT) ?: 0.0
    val extraPeriod = plan.extra.firstOrNull()?.let { plan.periodSeconds(it) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recording != null) {
                    Text("Recording · ${CarText.elapsed(now - recording.startMs)}", color = C.orangeText, fontFamily = Mono)
                    BigButton("Stop recording") { recorder.stop(EndReason.USER) }
                } else {
                    BigButton("Start recording", enabled = link is LinkState.Ready) { recorder.start() }
                    if (link !is LinkState.Ready) Text("Connect first (Drive tab).", color = C.subtle, fontSize = 13.sp)
                    (state as? RecState.Ended)?.let { Text("Last drive: ${it.reason.text}", color = C.muted, fontSize = 13.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Record every drive automatically", Modifier.weight(1f))
                    Switch(
                        checked = auto,
                        onCheckedChange = { auto = it; settings.autoRecord = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = C.orange, checkedThumbColor = C.surface),
                    )
                }
                Text(
                    String.format(Locale.US, "Dashboard values update about every %.1f s", dashPeriod) +
                        (extraPeriod?.let { String.format(Locale.US, ", extra values about every %.1f s", it) } ?: "") + ".",
                    color = C.subtle,
                    fontSize = 13.sp,
                )
            }
        }
        item { Section("VALUES") }
        items((Recording.LOCKED + Recording.ALWAYS).sortedBy { it.name } + Recording.WATCH, key = { "l${it.id}" }) { pid ->
            PidRowInner(pid, checked = true, enabled = false) {}
        }
        items(Recording.OPTIONAL_VALUES, key = { "o${it.id}" }) { pid ->
            PidRowInner(pid, pid.id in selected, enabled = true) { toggle(pid) }
        }
        item {
            Row(Modifier.fillMaxWidth().clickable { showRaw = !showRaw }.padding(vertical = 10.dp)) {
                Text((if (showRaw) "▾ " else "▸ ") + "RAW BLOCKS (FOR THE HUNT)", color = C.subtle, fontSize = 11.sp, letterSpacing = 1.2.sp)
            }
        }
        if (showRaw) {
            items(Recording.RAW_BLOCKS, key = { "r${it.id}" }) { pid ->
                PidRowInner(pid, pid.id in selected, enabled = true) { toggle(pid) }
            }
        }
        item { Section("LAST DRIVES") }
        val past = drives.filter { it.csv != recording?.file }
        if (past.isEmpty()) item { Text("No drives yet.", color = C.subtle, modifier = Modifier.padding(vertical = 8.dp)) }
        items(past, key = { it.csv.name }) { d ->
            DriveRow(d, onShare = { context.startActivity(shareIntent(context, d)) }, onDelete = { toDelete = d })
        }
        item { Text(" ", Modifier.height(24.dp)) }
    }

    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete drive?") },
            text = { Text(driveTitle(d)) },
            confirmButton = { TextButton(onClick = { recorder.delete(d); toDelete = null }) { Text("Delete", color = C.critFg) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = C.orange, contentColor = C.surface),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

@Composable
private fun Section(title: String) {
    Text(title, color = C.subtle, fontSize = 11.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

/** A ticked value; changes apply to the next recording (a running file keeps its columns). */
@Composable
private fun PidRowInner(pid: Pid, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pid.name + if (pid.verified) "" else " ❓", Modifier.weight(1f), color = if (checked) C.text else C.muted)
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
                enabled = enabled,
                colors = CheckboxDefaults.colors(checkedColor = C.orange, checkmarkColor = C.surface),
            )
        }
        HorizontalDivider(color = C.hairline)
    }
}

private fun driveTitle(d: Drive): String =
    SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(d.startMs))

@Composable
private fun DriveRow(d: Drive, onShare: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().background(C.raised, shape).border(1.dp, C.hairline, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val meta = d.meta
            val detail = if (meta == null) "Interrupted"
            else "${CarText.elapsed(meta.endMs - meta.startMs)} · ${meta.rows} rows · ${meta.reason.text}"
            Text(driveTitle(d), fontFamily = Mono, fontWeight = FontWeight.Bold)
            Text(detail, color = if (meta == null) C.warnFg else C.subtle, fontSize = 12.sp)
        }
        TextButton(onClick = onShare) { Text("Share", color = C.orangeText) }
        TextButton(onClick = onDelete) { Text("Delete", color = C.muted) }
    }
}
