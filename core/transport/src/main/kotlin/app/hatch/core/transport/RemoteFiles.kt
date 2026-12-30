package app.hatch.core.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import net.schmizz.sshj.sftp.FileMode
import net.schmizz.sshj.sftp.OpenMode
import net.schmizz.sshj.sftp.RemoteResourceInfo
import net.schmizz.sshj.sftp.SFTPClient
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet

data class RemoteEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val size: Long,
    /** Seconds since epoch. */
    val mtime: Long,
    val permissions: String,
)

/** Remote path helpers. Names come from the user or the server: validate before use. */
object RemotePaths {
    /** A single path component: no separators, no traversal, no control chars. */
    fun isValidName(name: String): Boolean =
        name.isNotEmpty() && name.length <= 255 && name != "." && name != ".." &&
            name.none { it == '/' || it == '\u0000' || it.code < 32 }

    fun join(dir: String, name: String): String {
        require(isValidName(name)) { "Nome non valido" }
        return if (dir.endsWith("/")) dir + name else "$dir/$name"
    }

    fun parent(path: String): String {
        val trimmed = path.trimEnd('/')
        if (trimmed.isEmpty()) return "/"
        val i = trimmed.lastIndexOf('/')
        return if (i <= 0) "/" else trimmed.substring(0, i)
    }

    /** Safe local file name suggestion for a remote name (download target). */
    fun localName(remoteName: String): String =
        remoteName.filter { it.code >= 32 && it !in "/\\:*?\"<>|" }.trim().trimStart('.').ifEmpty { "file" }.take(120)
}

/** SFTP over an existing SSH connection. One instance = one SFTP channel. */
class RemoteFiles internal constructor(private val sftp: SFTPClient) : Closeable {

    suspend fun home(): String = io { sftp.canonicalize(".") }

    suspend fun list(path: String): List<RemoteEntry> = io {
        sftp.ls(path)
            .filter { it.name != "." && it.name != ".." }
            .map { toEntry(it) }
            .sortedWith(compareBy<RemoteEntry>({ !it.isDirectory }, { it.name.lowercase() }))
    }

    suspend fun stat(path: String): RemoteEntry? = io {
        val a = sftp.statExistence(path) ?: return@io null
        RemoteEntry(
            name = path.substringAfterLast('/'), path = path, isDirectory = a.type == FileMode.Type.DIRECTORY,
            isSymlink = false, size = a.size, mtime = a.mtime, permissions = perms(a.mode.permissionsMask),
        )
    }

    /** Reads a whole file, refusing anything above [maxBytes]. */
    suspend fun readAll(path: String, maxBytes: Long): ByteArray = io {
        sftp.open(path, EnumSet.of(OpenMode.READ)).use { f ->
            val size = f.length()
            if (size > maxBytes) throw TransportError(TransportError.Kind.PROTOCOL, "File troppo grande ($size byte)")
            val buf = ByteArray(size.toInt())
            var off = 0
            while (off < buf.size) {
                val n = f.read(off.toLong(), buf, off, buf.size - off)
                if (n < 0) break
                off += n
            }
            if (off < buf.size) buf.copyOf(off) else buf
        }
    }

    /** Overwrites [path] in place (keeps owner and permissions). */
    suspend fun writeAll(path: String, bytes: ByteArray) = io {
        sftp.open(path, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)).use { f ->
            f.write(0, bytes, 0, bytes.size)
        }
    }

    suspend fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit) = withContext(Dispatchers.IO) {
        sftp.open(path, EnumSet.of(OpenMode.READ)).use { f ->
            f.ReadAheadRemoteFileInputStream(16).use { input -> copy(input, out, onProgress) }
        }
    }

    /** Creates or truncates [path]. Caller checks for existing files first. */
    suspend fun upload(input: InputStream, path: String, onProgress: (Long) -> Unit) = withContext(Dispatchers.IO) {
        sftp.open(path, EnumSet.of(OpenMode.WRITE, OpenMode.CREAT, OpenMode.TRUNC)).use { f ->
            f.RemoteFileOutputStream(0, 16).use { output -> copy(input, output, onProgress) }
        }
    }

    suspend fun mkdir(path: String) = io { sftp.mkdir(path) }
    suspend fun rename(from: String, to: String) = io { sftp.rename(from, to) }

    /** Deletes a file, a symlink, or an EMPTY directory (no recursive deletes). */
    suspend fun delete(entry: RemoteEntry) = io {
        if (entry.isDirectory && !entry.isSymlink) sftp.rmdir(entry.path) else sftp.rm(entry.path)
    }

    /** Safe from any thread (e.g. ViewModel.onCleared on main). */
    override fun close() {
        SshIo.submit { sftp.close() }
    }

    private fun toEntry(r: RemoteResourceInfo): RemoteEntry {
        val a = r.attributes
        val link = a.type == FileMode.Type.SYMLINK
        // For symlinks, follow once to know whether it points to a directory.
        val target = if (link) runCatching { sftp.stat(r.path) }.getOrNull() else null
        return RemoteEntry(
            name = r.name,
            path = r.path,
            isDirectory = (target ?: a).type == FileMode.Type.DIRECTORY,
            isSymlink = link,
            size = (target ?: a).size,
            mtime = a.mtime,
            permissions = perms(a.mode.permissionsMask),
        )
    }

    private suspend fun copy(input: InputStream, out: OutputStream, onProgress: (Long) -> Unit) {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            total += n
            onProgress(total)
        }
        out.flush()
    }

    private suspend fun <T> io(block: () -> T): T = try {
        runInterruptible(Dispatchers.IO) { block() }
    } catch (e: TransportError) {
        throw e
    } catch (e: Exception) {
        throw TransportError(TransportError.Kind.PROTOCOL, sftpMessage(e), e)
    }

    private fun sftpMessage(e: Exception): String {
        val m = e.message.orEmpty()
        return when {
            "No such file" in m -> "File o cartella inesistente"
            "Permission denied" in m -> "Permesso negato"
            "Failure" in m -> "Operazione non riuscita (la cartella è vuota? il file esiste già?)"
            else -> "Errore SFTP: $m"
        }
    }

    private fun perms(mask: Int): String {
        val chars = "rwxrwxrwx"
        return (0 until 9).joinToString("") { i -> if (mask and (1 shl (8 - i)) != 0) chars[i].toString() else "-" }
    }
}
