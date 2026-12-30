package com.elevendot04.k100

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Every edit is a preference or an imported file, so a backup is just those in a zip. */
object Backup {
    private val stores = listOf("picks", "crops", "regions", "frames", "style")
    private val imported = Regex("import-[A-Za-z0-9._]+\\.png")

    fun save(c: Context, to: Uri) {
        ZipOutputStream(c.contentResolver.openOutputStream(to, "wt")!!).use { zip ->
            stores.forEach { name ->
                zip.putNextEntry(ZipEntry("$name.tsv"))
                val lines = c.getSharedPreferences(name, Context.MODE_PRIVATE).all.map { (k, v) ->
                    "$k\t${if (v is Int) "i" else "s"}\t$v"
                }
                zip.write(lines.joinToString("\n").toByteArray())
            }
            c.filesDir.listFiles().orEmpty().filter { imported.matches(it.name) }.forEach {
                zip.putNextEntry(ZipEntry(it.name))
                zip.write(it.readBytes())
            }
        }
    }

    /** Reads the whole file before touching anything, so a wrong or broken zip changes nothing. */
    fun restore(c: Context, from: Uri) {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(c.contentResolver.openInputStream(from)!!).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
            }
        }
        require(stores.all { "$it.tsv" in entries }) { "Not a K100 backup" }
        stores.forEach { name ->
            val edit = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            String(entries.getValue("$name.tsv")).lines().filter { it.isNotEmpty() }.forEach { line ->
                val (key, type, value) = line.split("\t", limit = 3)
                if (type == "i") edit.putInt(key, value.toInt()) else edit.putString(key, value)
            }
            edit.commit()
        }
        c.filesDir.listFiles().orEmpty().filter { imported.matches(it.name) }.forEach { it.delete() }
        entries.filterKeys { imported.matches(it) }.forEach { (name, bytes) -> File(c.filesDir, name).writeBytes(bytes) }
    }
}

@Composable
fun BackupRow() {
    val activity = LocalContext.current as Activity
    fun attempt(done: String, action: () -> Unit) {
        val message = runCatching(action).fold({ done }, { "Failed: ${it.message}" })
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { attempt("Edits backed up") { Backup.save(activity, it) } }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { attempt("Edits restored") { Backup.restore(activity, it); activity.recreate() } }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ save.launch("k100-edits.zip") }, Modifier.weight(1f)) { Text("Back up") }
        OutlinedButton({ open.launch(arrayOf("application/zip", "application/octet-stream")) }, Modifier.weight(1f)) { Text("Restore") }
    }
}
