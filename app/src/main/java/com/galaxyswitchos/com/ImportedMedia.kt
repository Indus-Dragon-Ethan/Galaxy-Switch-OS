package com.galaxyswitchos.com

import android.content.Context
import android.net.Uri
import android.widget.Toast
import java.io.File
import java.security.MessageDigest
import java.security.DigestInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun copyLauncherMedia(context: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "imported_media").apply { mkdirs() }
        val temporary = File.createTempFile("import-", ".tmp", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = requireNotNull(context.contentResolver.openInputStream(uri))
            val length = DigestInputStream(input, digest).use { source ->
                temporary.outputStream().use { source.copyTo(it) }
            }
            check(length > 0)
            val name = digest.digest().joinToString("") { "%02x".format(it) }
            val destination = File(directory, name)
            check(destination.exists() || temporary.renameTo(destination) || destination.exists())
            Uri.fromFile(destination).toString()
        } finally {
            temporary.delete()
        }
    }

internal suspend fun importLauncherMedia(context: Context, uri: Uri, saved: (String) -> Unit) {
    val local = try {
        copyLauncherMedia(context, uri)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Toast.makeText(context, "No se pudo guardar el archivo en el launcher.", Toast.LENGTH_SHORT).show()
        return
    }
    saved(local)
}
