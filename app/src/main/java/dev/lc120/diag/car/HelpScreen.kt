package dev.lc120.diag.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import dev.lc120.diag.toyota.Help
import dev.lc120.diag.toyota.Pid

/** One live value explained: what it is, its scale, the normal readings and a note. Back returns to Details. */
class HelpScreen(carContext: CarContext, private val pid: Pid, private val help: Help) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val pane = Pane.Builder()
        rows(help).forEach { (title, text) -> pane.addRow(Row.Builder().setTitle(title).addText(text).build()) }
        return PaneTemplate.Builder(pane.build())
            .setHeader(Header.Builder().setTitle(pid.name).setStartHeaderAction(Action.BACK).build())
            .build()
    }

    companion object {
        /** The help as (title, text) rows, in reading order; the note only when there is one. */
        fun rows(help: Help): List<Pair<String, String>> = buildList {
            add("What it is" to help.what)
            add("Scale" to help.range)
            add("Normal" to help.normal)
            help.note?.let { add("Good to know" to it) }
        }
    }
}
