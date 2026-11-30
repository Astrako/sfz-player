package com.astrako.sfzplayer.recording

import androidx.compose.runtime.Immutable

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.astrako.sfzplayer.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class RecordingFile(
    val name: String,
    val audio: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val filePath: String? = null,
    val contentUri: String? = null,
    val location: String = ""
) {
    val displayName: String
        get() = MidiRecorder.readableName(name)

    val extension: String
        get() = name.substringAfterLast('.', "").lowercase(Locale.US)

    val key: String
        get() = contentUri ?: filePath ?: name
}

/**
 * Recordings can live in the app-specific Music folder or in a folder chosen
 * by the user through the Storage Access Framework. Audio is first captured to
 * a cache file because the native engine writes with fopen(); both audio and
 * MIDI are then copied to the selected destination.
 */
class RecordingStore(private val context: Context) {
    private val appRoot: File = run {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)
            ?: File(context.filesDir, "Music")
        File(base, "SfzPlayer Recordings")
    }
    private val tempRoot: File = File(context.cacheDir, "recordings")

    val appFolderPath: String
        get() = appRoot.absolutePath

    fun newBaseName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        return "SfzPlayer_$stamp"
    }

    fun newTempFile(extension: String): File {
        tempRoot.mkdirs()
        val file = File(tempRoot, "${newBaseName()}.$extension")
        if (file.exists()) file.delete()
        return file
    }

    fun folderLabel(treeUri: Uri?): String {
        if (treeUri == null) return context.getString(R.string.recording_location_app)
        val document = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        return document?.name?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.recording_location_custom)
    }

    fun saveFromTemp(
        temp: File,
        baseName: String,
        extension: String,
        treeUri: Uri?
    ): RecordingFile? {
        if (!temp.exists()) return null
        if (treeUri != null) {
            val saved = saveToTree(temp, baseName, extension, treeUri)
            if (saved != null) return saved
        }
        return saveToApp(temp, baseName, extension)
    }

    private fun saveToTree(
        temp: File,
        baseName: String,
        extension: String,
        treeUri: Uri
    ): RecordingFile? {
        val folder = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            ?: return null
        if (!folder.canWrite()) return null
        val mime = if (extension == "mid" || extension == "midi") {
            "audio/midi"
        } else {
            AudioRecordingFormat.fromExtension(extension)?.mimeType ?: "audio/wav"
        }
        val expectedName = "$baseName.$extension"
        var document = runCatching {
            folder.createFile(mime, expectedName)
        }.getOrNull() ?: return null
        if (document.name != expectedName) {
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(
                    context.contentResolver,
                    document.uri,
                    expectedName
                )
            }.getOrNull()
            if (renamedUri != null) {
                document = DocumentFile.fromSingleUri(context, renamedUri) ?: document
            }
        }
        val copied = runCatching {
            context.contentResolver.openOutputStream(document.uri, "w")?.use { output ->
                temp.inputStream().use { input -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
        if (!copied) {
            runCatching { document.delete() }
            return null
        }
        temp.delete()
        return RecordingFile(
            name = document.name ?: "$baseName.$extension",
            audio = extension != "mid",
            sizeBytes = document.length(),
            modifiedAt = document.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
            contentUri = document.uri.toString(),
            location = folder.name ?: context.getString(R.string.recording_location_custom)
        )
    }

    private fun saveToApp(
        temp: File,
        baseName: String,
        extension: String
    ): RecordingFile? {
        appRoot.mkdirs()
        val target = File(appRoot, "$baseName.$extension")
        val copied = runCatching {
            temp.copyTo(target, overwrite = false)
            true
        }.getOrDefault(false)
        if (!copied) return null
        temp.delete()
        return RecordingFile(
            name = target.name,
            audio = extension != "mid",
            sizeBytes = target.length(),
            modifiedAt = target.lastModified(),
            filePath = target.absolutePath,
            location = context.getString(R.string.recording_location_app)
        )
    }

    fun list(treeUri: Uri?): List<RecordingFile> {
        val items = mutableListOf<RecordingFile>()
        appRoot.listFiles()?.forEach { file ->
            val ext = file.extension.lowercase(Locale.US)
            if (file.isFile && ext in setOf("wav", "flac", "ogg", "mid", "midi", "rtx")) {
                items += RecordingFile(
                    name = normalizeName(file.name),
                    audio = ext in setOf("wav", "flac", "ogg"),
                    sizeBytes = file.length(),
                    modifiedAt = file.lastModified(),
                    filePath = file.absolutePath,
                    location = context.getString(R.string.recording_location_app)
                )
            }
        }
        if (treeUri != null) {
            val folder = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
            val label = folder?.name?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.recording_location_custom)
            runCatching { folder?.listFiles() }.getOrNull()?.forEach { document ->
                if (!document.isFile) return@forEach
                val name = document.name ?: return@forEach
                val extension = name.substringAfterLast('.', "").lowercase(Locale.US)
                if (extension !in setOf("wav", "flac", "ogg", "mid", "midi", "rtx")) {
                    return@forEach
                }
                items += RecordingFile(
                    name = normalizeName(name),
                    audio = extension in setOf("wav", "flac", "ogg"),
                    sizeBytes = document.length(),
                    modifiedAt = document.lastModified().takeIf { it > 0L }
                        ?: System.currentTimeMillis(),
                    contentUri = document.uri.toString(),
                    location = label
                )
            }
        }
        return items
            .distinctBy { "${it.name}|${it.sizeBytes}" }
            .sortedByDescending { it.modifiedAt }
    }

    private fun normalizeName(name: String): String {
        val lower = name.lowercase(Locale.US)
        return if (lower.endsWith(".mid.rtx")) name.dropLast(4) else name
    }

    fun delete(recording: RecordingFile): Boolean {
        recording.filePath?.let { return File(it).delete() }
        recording.contentUri?.let { value ->
            val uri = Uri.parse(value)
            return runCatching {
                DocumentFile.fromSingleUri(context, uri)?.delete() ?: false
            }.getOrDefault(false)
        }
        return false
    }

    fun uriFor(recording: RecordingFile): Uri? {
        recording.contentUri?.let { return Uri.parse(it) }
        val path = recording.filePath ?: return null
        return runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(path)
            )
        }.getOrNull()
    }

    fun readBytes(recording: RecordingFile): ByteArray? = runCatching {
        recording.filePath?.let { return File(it).readBytes() }
        recording.contentUri?.let { value ->
            return context.contentResolver.openInputStream(Uri.parse(value))?.use { it.readBytes() }
        }
        null
    }.getOrNull()

    fun mimeType(recording: RecordingFile): String =
        if (recording.extension == "mid" || recording.extension == "midi") {
            "audio/midi"
        } else {
            AudioRecordingFormat.fromExtension(recording.extension)?.mimeType ?: "audio/wav"
        }
}
