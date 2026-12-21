package dev.lc120.diag.car

import android.bluetooth.BluetoothManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import dev.lc120.diag.ac.AcHistory
import dev.lc120.diag.record.EndReason
import dev.lc120.diag.record.RecState
import dev.lc120.diag.record.Recorder
import dev.lc120.diag.session.Session

/**
 * The ⋮ menu of the dashboard: Connect/Disconnect, Rec/Stop rec, Mark, A/C, Trouble codes and Details.
 * An action goes back to the dashboard at once; the screens replace the menu.
 */
class MenuScreen(
    carContext: CarContext,
    private val session: Session,
    private val recorder: Recorder,
    private val surface: CarSurface,
    private val ac: AcHistory,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val recording = recorder.state.value is RecState.Recording
        // During a recording's dropout the link is down but being retried: still offer Disconnect.
        val connected = CarText.linkActive(session.link.value, recording)

        fun row(title: String, onClick: () -> Unit) =
            Row.Builder().setTitle(title).setOnClickListener(onClick).build()

        val items = ItemList.Builder()
            .addItem(row(if (connected) "Disconnect" else "Connect") {
                if (connected) {
                    session.disconnect()
                } else {
                    session.connectLast(carContext.getSystemService(BluetoothManager::class.java)?.adapter)
                }
                screenManager.pop()
            })
            .addItem(row(if (recording) "Stop recording" else "Start recording") {
                when {
                    recorder.state.value is RecState.Recording -> recorder.stop(EndReason.USER)
                    !recorder.start() -> CarToast.makeText(carContext, "Connect first", CarToast.LENGTH_SHORT).show()
                }
                screenManager.pop()
            })
            .addItem(row("Mark") {
                recorder.mark()
                CarToast.makeText(carContext, "Marked", CarToast.LENGTH_SHORT).show()
                screenManager.pop()
            })
            .addItem(row("A/C") {
                screenManager.pop()
                screenManager.push(AcScreen(carContext, session, surface, ac))
            })
            .addItem(row("Trouble codes") {
                screenManager.pop()
                screenManager.push(CodesScreen(carContext, session))
            })
            .addItem(row("Details") {
                screenManager.pop()
                screenManager.push(DetailsScreen(carContext, session))
            })
            .build()

        return ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle("LC120 Diag").setStartHeaderAction(Action.BACK).build())
            .setSingleList(items)
            .build()
    }
}
