package app.hatch.core.transport

import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * sshj does blocking socket I/O. Android forbids that on the main thread, and a packet that
 * is encrypted but then fails to send desyncs the whole session (the next keystroke gets
 * the connection dropped). Calls that UI code may make on the main thread (resize, close)
 * are therefore handed to these background threads.
 */
internal object SshIo {
    private val pool: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "HatchSshIo").apply { isDaemon = true }
    }

    /** Fire-and-forget; failures are ignored (the reader side reports a dead connection). */
    fun submit(task: () -> Unit) {
        runCatching { pool.execute { runCatching(task) } }
    }

    /** One thread per channel so control messages (window-change, close) keep their order. */
    fun serial(name: String): ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, name).apply { isDaemon = true }
    }
}
