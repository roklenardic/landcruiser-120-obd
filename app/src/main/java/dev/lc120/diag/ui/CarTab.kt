package dev.lc120.diag.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lc120.diag.DiagApp
import dev.lc120.diag.background.BackgroundFit
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Car screen settings: the background photo behind the Android Auto gauges, its dimming, and size advice. */
@Composable
fun CarTab(app: DiagApp) {
    val store = app.background
    val state by store.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            error = null
            scope.launch {
                store.setPhoto(context, uri).onFailure { error = "Could not use that photo: ${it.message}" }
                busy = false
            }
        }
    }

    var autoConnect by remember { mutableStateOf(app.carPrefs.autoConnect) }
    val carW = if (state.carW > 0) state.carW else BackgroundFit.DEFAULT_W
    val carH = if (state.carH > 0) state.carH else BackgroundFit.DEFAULT_H
    val shape = RoundedCornerShape(12.dp)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("CONNECTION", color = C.subtle, fontSize = 11.sp, letterSpacing = 1.2.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Connect automatically in the car", Modifier.weight(1f))
            Switch(
                checked = autoConnect,
                onCheckedChange = { autoConnect = it; app.carPrefs.autoConnect = it },
                colors = SwitchDefaults.colors(checkedTrackColor = C.orange, checkedThumbColor = C.surface),
            )
        }
        Text(
            if (app.session.hasLastDevice) "When the app opens in Android Auto it connects to the adapter you used last."
            else "Connect once from the Drive tab first; that adapter is then used automatically.",
            color = C.muted, fontSize = 13.sp,
        )

        Text("BACKGROUND PHOTO", color = C.subtle, fontSize = 11.sp, letterSpacing = 1.2.sp)
        Text("Shown dimmed behind the gauges on the car screen. It stays on this phone.", color = C.muted, fontSize = 13.sp)

        // Preview in the car screen's shape, with a sample value to judge legibility.
        Box(
            Modifier.fillMaxWidth().aspectRatio(carW.toFloat() / carH).clip(shape)
                .background(C.surface).border(1.dp, C.hairline, shape),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = remember(state.version) { store.bitmap() }
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(C.surface.copy(alpha = state.dim)))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("1850", fontFamily = Mono, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = C.text)
                Text("rpm", color = C.subtle, fontSize = 12.sp)
            }
        }

        Text(BackgroundFit.advice(state.carW, state.carH), color = C.muted, fontSize = 13.sp)
        if (state.hasPhoto) {
            val issues = BackgroundFit.issues(state.photoW, state.photoH, carW, carH)
            BackgroundFit.issueText(issues, state.photoW, state.photoH)?.let { Text(it, color = C.warnFg, fontSize = 13.sp) }
        }
        error?.let { Text(it, color = C.critFg, fontSize = 13.sp) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy,
                modifier = Modifier.weight(1f).height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.orange, contentColor = C.surface),
            ) { Text(if (busy) "Saving…" else if (state.hasPhoto) "Choose another" else "Choose photo", fontWeight = FontWeight.Bold) }
            if (state.hasPhoto) {
                OutlinedButton(onClick = store::remove, modifier = Modifier.weight(1f).height(48.dp)) { Text("Remove") }
            }
        }

        if (state.hasPhoto) {
            Text("Dimming · ${(state.dim * 100).roundToInt()} %", color = C.muted, fontSize = 13.sp)
            Slider(
                value = state.dim,
                onValueChange = store::setDim,
                valueRange = BackgroundFit.DIM_MIN..BackgroundFit.DIM_MAX,
                colors = SliderDefaults.colors(thumbColor = C.orange, activeTrackColor = C.orange),
            )
        }
    }
}
