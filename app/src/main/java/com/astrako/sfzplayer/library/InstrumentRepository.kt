package com.astrako.sfzplayer.library

import androidx.compose.runtime.Immutable

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.math.max

@Immutable
data class InstrumentEntry(
    val id: String,
    val folder: String,
    val sfzPath: String,
    val displayName: String,
    val importedAt: Long,
    val sizeBytes: Long,
    val isDemo: Boolean = false,
    val tags: List<String> = emptyList(),
    val lastUsedAt: Long = 0L
) {
    fun folderFile(context: Context): File = File(File(context.filesDir, "instruments"), folder)
    fun sfzFile(context: Context): File = File(folderFile(context), sfzPath)
}

data class ImportProgress(
    val filesCopied: Int = 0,
    val bytesCopied: Long = 0,
    val entriesDone: Int = 0,
    val entriesTotal: Int = 0,
    val currentName: String? = null
)

enum class ImportFailure {
    Empty,
    NoSfz,
    Unsupported,
    TooLarge,
    LowSpace,
    ReadError,
    Cancelled
}

class ImportException(val failure: ImportFailure, cause: Throwable? = null) :
    Exception(cause?.message ?: failure.name, cause)

class InstrumentRepository(private val context: Context) {
    private val rootDir = File(context.filesDir, "instruments")
    private val manifestFile = File(context.filesDir, "library.json")
    private val _entries = MutableStateFlow<List<InstrumentEntry>>(emptyList())
    val entries: StateFlow<List<InstrumentEntry>> = _entries.asStateFlow()
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var persistJob: Job? = null

    init {
        rootDir.mkdirs()
        persistScope.launch {
            _entries.value = readManifest()
            _ready.value = true
        }
    }

    fun find(id: String?): InstrumentEntry? = _entries.value.firstOrNull { it.id == id }

    suspend fun importFolder(uri: Uri, onProgress: (ImportProgress) -> Unit): List<InstrumentEntry> =
        withContext(Dispatchers.IO) {
            val temp = File(context.cacheDir, "import-${UUID.randomUUID()}")
            temp.mkdirs()
            try {
                val tree = DocumentFile.fromTreeUri(context, uri)
                    ?: throw ImportException(ImportFailure.ReadError)
                if (!tree.isDirectory) throw ImportException(ImportFailure.ReadError)
                ensureFreeSpace(32L * 1024 * 1024)
                val progress = CopyStats()
                copyDocument(tree, temp, progress, onProgress)
                if (progress.files == 0) throw ImportException(ImportFailure.Empty)
                finalizeImport(temp, onProgress)
            } catch (t: Throwable) {
                if (t is ImportException || t is kotlinx.coroutines.CancellationException) throw t
                throw ImportException(ImportFailure.ReadError, t)
            } finally {
                temp.deleteRecursively()
            }
        }

    suspend fun importZip(uri: Uri, onProgress: (ImportProgress) -> Unit): List<InstrumentEntry> =
        withContext(Dispatchers.IO) {
            val temp = File(context.cacheDir, "import-${UUID.randomUUID()}")
            val zipCopy = File(context.cacheDir, "import-${UUID.randomUUID()}.zip")
            temp.mkdirs()
            try {
                ensureFreeSpace(32L * 1024 * 1024)
                var copied = 0L
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(zipCopy).use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (copied > MAX_IMPORT_BYTES) throw ImportException(ImportFailure.TooLarge)
                            onProgress(ImportProgress(bytesCopied = copied, currentName = zipCopy.name))
                        }
                    }
                } ?: throw ImportException(ImportFailure.ReadError)

                ZipFile(zipCopy).use { zip ->
                    val zipEntries = zip.entries().toList().filterNot { it.isDirectory }
                    if (zipEntries.isEmpty()) throw ImportException(ImportFailure.Empty)
                    var totalUncompressed = 0L
                    for (entry in zipEntries) {
                        if (entry.size > 0) totalUncompressed += entry.size
                        if (totalUncompressed > MAX_IMPORT_BYTES) {
                            throw ImportException(ImportFailure.TooLarge)
                        }
                    }
                    ensureFreeSpace(totalUncompressed + 64L * 1024 * 1024)
                    val nonJunk = zipEntries.filterNot { isJunkPath(it.name) }
                    if (nonJunk.isEmpty()) throw ImportException(ImportFailure.Empty)
                    var done = 0
                    var bytes = 0L
                    val canonicalRoot = temp.canonicalFile
                    for (entry in nonJunk) {
                        coroutineContext.ensureActive()
                        val relative = sanitizeZipPath(entry.name) ?: continue
                        val dest = File(temp, relative)
                        if (!dest.canonicalPath.startsWith(canonicalRoot.path + File.separator)) {
                            throw ImportException(ImportFailure.ReadError)
                        }
                        dest.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(dest).use { output ->
                                val buffer = ByteArray(1024 * 1024)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    bytes += read
                                    if (bytes > MAX_IMPORT_BYTES) {
                                        throw ImportException(ImportFailure.TooLarge)
                                    }
                                }
                            }
                        }
                        done++
                        onProgress(
                            ImportProgress(
                                filesCopied = done,
                                bytesCopied = bytes,
                                entriesDone = done,
                                entriesTotal = nonJunk.size,
                                currentName = entry.name.substringAfterLast('/')
                            )
                        )
                    }
                }
                if (temp.listFiles()?.isEmpty() != false) throw ImportException(ImportFailure.Empty)
                finalizeImport(temp, onProgress)
            } catch (t: Throwable) {
                if (t is ImportException || t is kotlinx.coroutines.CancellationException) throw t
                throw ImportException(ImportFailure.ReadError, t)
            } finally {
                zipCopy.delete()
                temp.deleteRecursively()
            }
        }

    suspend fun importUri(uri: Uri, onProgress: (ImportProgress) -> Unit): List<InstrumentEntry> =
        withContext(Dispatchers.IO) {
            val name = displayName(uri)
            when (name.substringAfterLast('.', "").lowercase()) {
                "zip" -> importZip(uri, onProgress)
                "sf2" -> importFile(uri, onProgress, name)
                else -> throw ImportException(ImportFailure.Unsupported)
            }
        }

    suspend fun importFile(
        uri: Uri,
        onProgress: (ImportProgress) -> Unit,
        knownName: String? = null
    ): List<InstrumentEntry> = withContext(Dispatchers.IO) {
        val temp = File(context.cacheDir, "import-${UUID.randomUUID()}")
        temp.mkdirs()
        try {
            val originalName = knownName ?: displayName(uri)
            val extension = originalName.substringAfterLast('.', "").lowercase()
            if (extension != "sfz" && extension != "sf2") {
                throw ImportException(ImportFailure.Unsupported)
            }
            ensureFreeSpace(32L * 1024 * 1024)
            val safeName = originalName
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .trim()
                .take(120)
                .ifBlank { "instrument.$extension" }
            val destination = File(temp, safeName)
            var copied = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (copied > MAX_IMPORT_BYTES) throw ImportException(ImportFailure.TooLarge)
                        onProgress(
                            ImportProgress(
                                filesCopied = 1,
                                bytesCopied = copied,
                                currentName = safeName
                            )
                        )
                    }
                }
            } ?: throw ImportException(ImportFailure.ReadError)
            if (copied == 0L) throw ImportException(ImportFailure.Empty)
            finalizeImport(temp, onProgress)
        } catch (t: Throwable) {
            if (t is ImportException || t is kotlinx.coroutines.CancellationException) throw t
            throw ImportException(ImportFailure.ReadError, t)
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun displayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) {
                            val value = cursor.getString(index)
                            if (!value.isNullOrBlank()) return value
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "instrument.sf2"
    }

    suspend fun installDemo(onProgress: (ImportProgress) -> Unit = {}): InstrumentEntry =
        withContext(Dispatchers.IO) {
            existingDemo()?.let { return@withContext it }
            val temp = File(context.cacheDir, "demo-${UUID.randomUUID()}")
            temp.mkdirs()
            try {
                ensureFreeSpace(16L * 1024 * 1024)
                copyAssetDirectory("demo", temp)
                if (temp.listFiles()?.isEmpty() != false) throw ImportException(ImportFailure.Empty)
                val created = finalizeImport(temp, onProgress, forceDemo = true)
                created.firstOrNull() ?: throw ImportException(ImportFailure.NoSfz)
            } catch (t: Throwable) {
                if (t is ImportException || t is kotlinx.coroutines.CancellationException) throw t
                throw ImportException(ImportFailure.ReadError, t)
            } finally {
                temp.deleteRecursively()
            }
        }

    fun rename(entry: InstrumentEntry, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        synchronized(this) {
            _entries.value = _entries.value.map {
                if (it.id == entry.id) it.copy(displayName = clean) else it
            }
            persist()
        }
    }

    fun setTags(entry: InstrumentEntry, tags: List<String>) {
        val normalized = tags
            .map { it.trim().take(24) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(8)
        synchronized(this) {
            _entries.value = _entries.value.map {
                if (it.id == entry.id) it.copy(tags = normalized) else it
            }
            persist()
        }
    }

    fun markUsed(entry: InstrumentEntry) {
        synchronized(this) {
            _entries.value = _entries.value.map {
                if (it.id == entry.id) it.copy(lastUsedAt = System.currentTimeMillis()) else it
            }
            persist()
        }
    }

    fun delete(entry: InstrumentEntry) {
        synchronized(this) {
            val remaining = _entries.value.filterNot { it.id == entry.id }
            _entries.value = remaining
            if (remaining.none { it.folder == entry.folder }) {
                File(rootDir, entry.folder).deleteRecursively()
            }
            persist()
        }
    }

    /**
     * Replaces duplicate sample files with hard links. The operation is
     * idempotent and keeps every path intact, so SFZ/SF2 regions continue to
     * resolve while the filesystem stores only one copy per content hash.
     */
    fun deduplicateSamples(): Pair<Int, Long> {
        val sampleExtensions = setOf("wav", "aif", "aiff", "flac", "ogg", "mp3")
        val originals = mutableMapOf<String, File>()
        var links = 0
        var savedBytes = 0L
        for (entry in _entries.value) {
            entry.folderFile(context).walkTopDown().forEach { file ->
                if (!file.isFile || file.length() < 64L * 1024L) return@forEach
                if (file.extension.lowercase() !in sampleExtensions) return@forEach
                val hash = sha256(file) ?: return@forEach
                val original = originals[hash]
                if (original == null) {
                    originals[hash] = file
                    return@forEach
                }
                if (original.absolutePath == file.absolutePath) return@forEach
                val temp = File(file.parentFile, "${file.name}.dedup")
                if (!file.renameTo(temp)) return@forEach
                val linked = runCatching {
                    Files.createLink(file.toPath(), original.toPath())
                }.isSuccess
                if (linked) {
                    savedBytes += temp.length()
                    temp.delete()
                    ++links
                } else if (!temp.renameTo(file)) {
                    runCatching { temp.copyTo(file, overwrite = true) }
                    temp.delete()
                }
            }
        }
        return links to savedBytes
    }

    private fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    fun allSfzFiles(entry: InstrumentEntry): List<File> =
        entry.folderFile(context).walkTopDown()
            .filter {
                it.isFile && (it.extension.equals("sfz", ignoreCase = true) ||
                    it.extension.equals("sf2", ignoreCase = true))
            }
            .toList()

    private fun existingDemo(): InstrumentEntry? = _entries.value.firstOrNull { it.isDemo }

    private fun ensureFreeSpace(required: Long) {
        val available = context.filesDir.usableSpace
        if (available in 1 until required) throw ImportException(ImportFailure.LowSpace)
    }

    private suspend fun copyDocument(
        document: DocumentFile,
        destination: File,
        stats: CopyStats,
        onProgress: (ImportProgress) -> Unit
    ) {
        coroutineContext.ensureActive()
        val name = sanitizeName(document.name) ?: return
        if (name.startsWith(".") || name == "Thumbs.db") return
        if (document.isDirectory) {
            if (name == "__MACOSX") return
            val childDir = File(destination, name)
            childDir.mkdirs()
            for (child in document.listFiles()) {
                copyDocument(child, childDir, stats, onProgress)
            }
        } else {
            val target = File(destination, name)
            target.parentFile?.mkdirs()
            val length = document.length().coerceAtLeast(0L)
            if (stats.bytes + length > MAX_IMPORT_BYTES) throw ImportException(ImportFailure.TooLarge)
            ensureFreeSpace(max(32L * 1024 * 1024, length + 16L * 1024 * 1024))
            val input = context.contentResolver.openInputStream(document.uri)
                ?: throw ImportException(ImportFailure.ReadError)
            input.use { source ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        stats.bytes += read
                        if (stats.bytes > MAX_IMPORT_BYTES) throw ImportException(ImportFailure.TooLarge)
                        onProgress(
                            ImportProgress(
                                filesCopied = stats.files + 1,
                                bytesCopied = stats.bytes,
                                currentName = target.name
                            )
                        )
                    }
                }
            }
            stats.files++
            onProgress(
                ImportProgress(
                    filesCopied = stats.files,
                    bytesCopied = stats.bytes,
                    currentName = target.name
                )
            )
        }
    }

    private suspend fun copyAssetDirectory(assetPath: String, destination: File) {
        val assets = context.assets
        val children = assets.list(assetPath) ?: emptyArray()
        if (children.isEmpty()) {
            coroutineContext.ensureActive()
            destination.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output, 1024 * 1024)
                }
            }
        } else {
            destination.mkdirs()
            for (child in children) {
                copyAssetDirectory("$assetPath/$child", File(destination, child))
            }
        }
    }

    private suspend fun finalizeImport(
        temp: File,
        onProgress: (ImportProgress) -> Unit,
        forceDemo: Boolean = false
    ): List<InstrumentEntry> {
        coroutineContext.ensureActive()
        val candidates = findSfzCandidates(temp)
        if (candidates.isEmpty()) throw ImportException(ImportFailure.NoSfz)

        val folderId = UUID.randomUUID().toString()
        val destination = File(rootDir, folderId)
        rootDir.mkdirs()
        if (!temp.renameTo(destination)) {
            destination.mkdirs()
            temp.copyRecursively(destination, overwrite = true)
        }
        val size = folderSize(destination)
        val sfzFiles = candidates.map { candidate ->
            File(destination, candidate.relativePath)
        }

        val now = System.currentTimeMillis()
        val created = mutableListOf<InstrumentEntry>()
        synchronized(this) {
            val usedNames = _entries.value.map { it.displayName.lowercase() }.toMutableSet()
            for (sfz in sfzFiles) {
                val relativePath = sfz.relativeTo(destination).invariantSeparatorsPath
                val baseName = prettifyName(sfz.nameWithoutExtension)
                // The flat root of an import uses the generated folder id as its
                // parent; it is not a meaningful name for disambiguation.
                val parentHint = sfz.parentFile
                    ?.takeIf { it != destination }
                    ?.name
                val unique = uniqueName(baseName, parentHint, usedNames)
                usedNames.add(unique.lowercase())
                created.add(
                    InstrumentEntry(
                        id = UUID.randomUUID().toString(),
                        folder = folderId,
                        sfzPath = relativePath,
                        displayName = unique,
                        importedAt = now,
                        sizeBytes = size,
                        isDemo = forceDemo
                    )
                )
            }
            _entries.value = _entries.value + created
            persist()
        }
        onProgress(ImportProgress(filesCopied = 1, entriesDone = created.size, entriesTotal = created.size))
        return created
    }

    private fun findSfzCandidates(root: File): List<SfzCandidate> {
        val all = root.walkTopDown()
            .onEnter { it.name != "__MACOSX" }
            .filter {
                it.isFile && (it.extension.equals("sfz", ignoreCase = true) ||
                    it.extension.equals("sf2", ignoreCase = true))
            }
            .map { file ->
                val relative = file.relativeTo(root).invariantSeparatorsPath
                val segments = relative.split('/').dropLast(1).map { it.lowercase() }
                SfzCandidate(relative, segments.size, segments)
            }
            .toList()
        if (all.isEmpty()) return emptyList()
        val fragmentDirs = setOf("include", "includes", "lib", "libs", "library", "definitions", "fragments", "private")
        val primary = all.filterNot { candidate -> candidate.directories.any { it in fragmentDirs } }
        val pool = if (primary.isNotEmpty()) primary else all
        val minDepth = pool.minOf { it.depth }
        return pool.filter { it.depth == minDepth }.sortedBy { it.relativePath }
    }

    private fun uniqueName(base: String, parent: String?, used: Set<String>): String {
        val safeBase = base.ifBlank { "Instrument" }
        if (safeBase.lowercase() !in used) return safeBase
        val hint = parent?.let { prettifyName(it) }?.takeIf { it.isNotBlank() && it != safeBase }
        if (hint != null) {
            val withHint = "$safeBase · $hint"
            if (withHint.lowercase() !in used) return withHint
        }
        var index = 2
        while ("$safeBase $index".lowercase() in used) index++
        return "$safeBase $index"
    }

    private fun prettifyName(name: String): String =
        name.replace('_', ' ').replace(Regex("\\s+"), " ").trim()

    private fun folderSize(folder: File): Long {
        var total = 0L
        folder.walkTopDown().filter { it.isFile }.forEach { total += it.length() }
        return total
    }

    private fun readManifest(): List<InstrumentEntry> {
        if (!manifestFile.exists()) return emptyList()
        return try {
            val root = JSONObject(manifestFile.readText())
            val entries = root.optJSONArray("entries") ?: JSONArray()
            val result = mutableListOf<InstrumentEntry>()
            for (i in 0 until entries.length()) {
                val obj = entries.optJSONObject(i) ?: continue
                val entry = InstrumentEntry(
                    id = obj.optString("id"),
                    folder = obj.optString("folder"),
                    sfzPath = obj.optString("sfzPath"),
                    displayName = obj.optString("displayName"),
                    importedAt = obj.optLong("importedAt"),
                    sizeBytes = obj.optLong("sizeBytes"),
                    isDemo = obj.optBoolean("isDemo", false),
                    tags = buildList {
                        val tags = obj.optJSONArray("tags") ?: return@buildList
                        for (tagIndex in 0 until tags.length()) {
                            tags.optString(tagIndex).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    },
                    lastUsedAt = obj.optLong("lastUsedAt", 0L)
                )
                if (entry.id.isNotBlank() && File(File(rootDir, entry.folder), entry.sfzPath).exists()) {
                    result.add(entry)
                }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun flush() {
        synchronized(this) {
            if (!_ready.value) return
            persistJob?.cancel()
            persistJob = null
            persistNow()
        }
    }

    private fun persist() {
        if (!_ready.value) return
        synchronized(this) {
            persistJob?.cancel()
            persistJob = persistScope.launch {
                delay(400)
                persistNow()
            }
        }
    }

    @Synchronized
    private fun persistNow() {
        val root = JSONObject()
        root.put("version", 1)
        val array = JSONArray()
        for (entry in _entries.value) {
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("folder", entry.folder)
                    put("sfzPath", entry.sfzPath)
                    put("displayName", entry.displayName)
                    put("importedAt", entry.importedAt)
                    put("sizeBytes", entry.sizeBytes)
                    put("isDemo", entry.isDemo)
                    put("tags", JSONArray(entry.tags))
                    put("lastUsedAt", entry.lastUsedAt)
                }
            )
        }
        root.put("entries", array)
        val temp = File(context.filesDir, "library.json.tmp")
        temp.writeText(root.toString())
        if (!temp.renameTo(manifestFile)) {
            manifestFile.writeText(root.toString())
            temp.delete()
        }
    }

    private fun sanitizeName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        var clean = name.replace('/', '_').replace('\\', '_')
        clean = clean.replace("\u0000", "")
        if (clean == "." || clean == "..") return null
        return clean.take(180)
    }

    private fun sanitizeZipPath(path: String): String? {
        val parts = path.replace('\\', '/').split('/')
        val safe = parts.filter { it.isNotEmpty() && it != "." && it != ".." }
            .map { sanitizeName(it) ?: return null }
        if (safe.isEmpty()) return null
        return safe.joinToString("/")
    }

    private fun isJunkPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.startsWith("__macosx/") || lower.endsWith("/.ds_store") ||
            lower.endsWith(".ds_store") || lower.endsWith("thumbs.db")
    }

    private data class CopyStats(var files: Int = 0, var bytes: Long = 0)

    private data class SfzCandidate(
        val relativePath: String,
        val depth: Int,
        val directories: List<String>
    )

    companion object {
        private const val MAX_IMPORT_BYTES = 8L * 1024 * 1024 * 1024
    }
}
