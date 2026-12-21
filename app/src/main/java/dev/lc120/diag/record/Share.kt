package dev.lc120.diag.record

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider

/** Android share sheet for one drive's CSV (email, Drive, chat …). */
fun shareIntent(context: Context, drive: Drive): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", drive.csv)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "LC120 drive ${drive.csv.nameWithoutExtension.removePrefix("drive-")}")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, "Share drive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
