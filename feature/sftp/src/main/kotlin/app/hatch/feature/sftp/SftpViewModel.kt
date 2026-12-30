package app.hatch.feature.sftp

import android.content.ContentResolver
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.hatch.core.transport.RemoteEntry
import app.hatch.core.transport.RemoteFiles
import app.hatch.core.transport.RemotePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

class SftpViewModel(private val open: suspend () -> RemoteFiles?) : ViewModel() {

    data class Transfer(
        val label: String,
        val done: Long,
        val total: Long,
        val upload: Boolean,
        /** elapsedRealtime at start, for the speed readout. */
        val startedAt: Long,
    ) {
        val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null

        fun bytesPerSecond(now: Long): Long {
            val ms = now - startedAt
            return if (ms < 300) 0 else done * 1000 / ms
        }
    }

    data class Editor(
        val entry: RemoteEntry,
        val original: String,
        val text: String,
        /** Remote mtime/size when loaded, to detect concurrent changes. */
        val loadedMtime: Long,
        val loadedSize: Long,
        val saving: Boolean = false,
    ) {
        val dirty get() = text != original
    }

    data class State(
        val path: String = "",
        val entries: List<RemoteEntry> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null,
        val message: String? = null,
        val transfer: Transfer? = null,
        val editor: Editor? = null,
        /** Set when saving would overwrite a file changed on the server meanwhile. */
        val conflict: Boolean = false,
        val disconnected: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var files: RemoteFiles? = null

    init {
        viewModelScope.launch {
            val f = runCatching { open() }.getOrNull()
            if (f == null) {
                _state.update { it.copy(loading = false, disconnected = true) }
                return@launch
            }
            files = f
            val home = runCatching { f.home() }.getOrDefault("/")
            navigate(home)
        }
    }

    fun navigate(path: String) = run("Apertura") { f ->
        val list = f.list(path)
        _state.update { it.copy(path = path, entries = list, error = null) }
    }

    fun refresh() = navigate(state.value.path)
    fun up() = navigate(RemotePaths.parent(state.value.path))
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun mkdir(name: String) = run("Creazione") { f ->
        f.mkdir(RemotePaths.join(state.value.path, name))
        reload(f)
    }

    fun rename(entry: RemoteEntry, newName: String) = run("Rinomina") { f ->
        val target = RemotePaths.join(RemotePaths.parent(entry.path), newName)
        if (f.stat(target) != null) error("Esiste già un elemento con questo nome")
        f.rename(entry.path, target)
        reload(f)
    }

    fun delete(entry: RemoteEntry) = run("Eliminazione") { f ->
        f.delete(entry)
        reload(f)
        _state.update { it.copy(message = "Eliminato ${entry.name}") }
    }

    fun download(entry: RemoteEntry, target: Uri, resolver: ContentResolver) = run(null) { f ->
        withContext(Dispatchers.IO) {
            val started = SystemClock.elapsedRealtime()
            resolver.openOutputStream(target, "wt")?.use { out ->
                f.download(entry.path, out) { n -> progress(entry.name, n, entry.size, false, started) }
            } ?: error("Impossibile scrivere il file locale")
        }
        _state.update { it.copy(transfer = null, message = "Scaricato ${entry.name}") }
    }

    /** Uploads into the current directory; [overwrite] must be true to replace an existing file. */
    fun upload(source: Uri, resolver: ContentResolver, overwrite: Boolean = false, onExists: (String) -> Unit) = run(null) { f ->
        val (name, size) = withContext(Dispatchers.IO) { displayNameAndSize(resolver, source) }
        val safe = if (RemotePaths.isValidName(name)) name else RemotePaths.localName(name)
        val target = RemotePaths.join(state.value.path, safe)
        if (!overwrite && f.stat(target) != null) {
            onExists(safe)
            return@run
        }
        withContext(Dispatchers.IO) {
            val started = SystemClock.elapsedRealtime()
            resolver.openInputStream(source)?.use { input ->
                f.upload(input, target) { n -> progress(safe, n, size, true, started) }
            } ?: error("Impossibile leggere il file")
        }
        _state.update { it.copy(transfer = null, message = "Caricato $safe") }
        reload(f)
    }

    fun openEditor(entry: RemoteEntry) = run("Apertura") { f ->
        val bytes = f.readAll(entry.path, MAX_EDIT_BYTES)
        val text = decodeUtf8Text(bytes) ?: error("Il file non è testo UTF-8: non modificabile qui")
        val st = f.stat(entry.path)
        _state.update {
            it.copy(editor = Editor(entry, text, text, st?.mtime ?: entry.mtime, st?.size ?: entry.size))
        }
    }

    fun editText(text: String) = _state.update { s -> s.copy(editor = s.editor?.copy(text = text)) }
    fun closeEditor() = _state.update { it.copy(editor = null, conflict = false) }
    fun dismissConflict() = _state.update { it.copy(conflict = false) }

    fun save(force: Boolean = false) {
        val ed = state.value.editor ?: return
        run(null) { f ->
            if (!force) {
                val now = f.stat(ed.entry.path)
                if (now != null && (now.mtime != ed.loadedMtime || now.size != ed.loadedSize)) {
                    _state.update { it.copy(conflict = true) }
                    return@run
                }
            }
            _state.update { s -> s.copy(conflict = false, editor = s.editor?.copy(saving = true)) }
            val bytes = ed.text.toByteArray(Charsets.UTF_8)
            f.writeAll(ed.entry.path, bytes)
            val st = f.stat(ed.entry.path)
            _state.update { s ->
                s.copy(
                    message = "Salvato",
                    editor = s.editor?.copy(
                        original = ed.text, saving = false,
                        loadedMtime = st?.mtime ?: 0, loadedSize = st?.size ?: bytes.size.toLong(),
                    ),
                )
            }
        }
    }

    private suspend fun reload(f: RemoteFiles) {
        val list = f.list(state.value.path)
        _state.update { it.copy(entries = list) }
    }

    private fun progress(label: String, done: Long, total: Long, upload: Boolean, started: Long) =
        _state.update { it.copy(transfer = Transfer(label, done, total, upload, started)) }

    private fun run(loadingLabel: String?, block: suspend (RemoteFiles) -> Unit) {
        val f = files ?: return
        viewModelScope.launch {
            if (loadingLabel != null) _state.update { it.copy(loading = true) }
            try {
                block(f)
            } catch (e: Exception) {
                val msg = e.message ?: "Errore"
                _state.update { s -> s.copy(message = msg, transfer = null, editor = s.editor?.copy(saving = false)) }
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    override fun onCleared() {
        files?.close()
    }

    companion object {
        const val MAX_EDIT_BYTES = 1L * 1024 * 1024

        /** Strict UTF-8 decode; null for binary (NUL bytes or invalid sequences). */
        fun decodeUtf8Text(bytes: ByteArray): String? {
            if (bytes.any { it == 0.toByte() }) return null
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: Exception) {
                null
            }
        }

        private fun displayNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String, Long> {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) return (c.getString(0) ?: "file") to (if (c.isNull(1)) -1L else c.getLong(1))
            }
            return "file" to -1L
        }
    }
}
