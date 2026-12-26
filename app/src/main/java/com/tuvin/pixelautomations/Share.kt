package com.tuvin.pixelautomations

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import androidx.core.content.FileProvider
import com.tuvin.pixelautomations.model.Automation
import com.tuvin.pixelautomations.model.AutomationJson
import com.tuvin.pixelautomations.setup.bare
import com.tuvin.pixelautomations.setup.t
import java.io.File

/** What a file with [list] is called: like the only automation in it, without what a file name can't have, half an emoji among it. */
fun fileNameFor(list: List<Automation>): String {
    val title = (list.singleOrNull()?.title?.bare() ?: "Cuelet").encodeToByteArray().decodeToString()
    val name = title.map { if (it in "\\/:*?\"<>|%" || it.isISOControl()) ' ' else it }.joinToString("").replace(Regex(" +"), " ").trim(' ', '.')
    val end = name.offsetByCodePoints(0, minOf(40, name.codePointCount(0, name.length)))
    return name.substring(0, end).trim(' ', '.').ifEmpty { "Cuelet" } + ".json"
}

/** Offers the automations to the other apps as a file that Import reads. What is typed in Connections is never in it. */
fun Activity.share(list: List<Automation>) {
    val folder = File(cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
    val file = File(folder, fileNameFor(list)).apply { writeText(AutomationJson.encodeAll(list)) }
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, file.name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(file.name, uri) // Android's own preview may read it too
    startActivity(Intent.createChooser(send, t("Share")))
}
