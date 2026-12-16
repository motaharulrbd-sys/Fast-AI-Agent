package ai.antigem.fastai.data.devtools

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread

/** Shared on-device workspace for Terminal / Linux Server / Code Editor. */
object DevWorkspace {
    fun dir(context: Context): File {
        val dir = File(context.filesDir, "fastai-workspace")
        if (!dir.exists()) dir.mkdirs()
        val index = File(dir, "index.html")
        if (!index.exists()) {
            index.writeText(
                "<!DOCTYPE html>\n<html>\n<head>\n" +
                    "  <title>My Website</title>\n" +
                    "  <link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n" +
                    "  <h1>Hello</h1>\n  <p>Welcome</p>\n" +
                    "  <script src=\"app.js\"></script>\n</body>\n</html>\n"
            )
        }
        val css = File(dir, "style.css")
        if (!css.exists()) css.writeText("body { font-family: sans-serif; padding: 24px; }\nh1 { color: #0FB86A; }\n")
        val js = File(dir, "app.js")
        if (!js.exists()) js.writeText("console.log('Fast AI');\n")
        return dir
    }

    fun sizeBytes(dir: File): Long =
        dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
}

/**
 * AI Agents (FastCode systems inside Fast AI). Each agent runs on the
 * user's own saved API key for its provider (BYOK, API Hub) — no key,
 * no fake reply: chat falls back to the normal chain.
 */
data class AiAgent(val name: String, val providerName: String)

object AiAgents {
    val all = listOf(
        AiAgent("Claude Code", "Anthropic"),
        AiAgent("Codex", "OpenAI"),
        AiAgent("OpenCode", "OpenRouter"),
        AiAgent("Antigravity", "Gemini"),
        AiAgent("DeepSeek", "DeepSeek")
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences("fastai_agents", Context.MODE_PRIVATE)

    fun selectedName(context: Context): String =
        prefs(context).getString("selected_agent", "Claude Code") ?: "Claude Code"

    fun setSelected(context: Context, name: String) {
        prefs(context).edit().putString("selected_agent", name).apply()
    }

    fun autoShift(context: Context): Boolean =
        prefs(context).getBoolean("auto_shift", true)

    fun setAutoShift(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("auto_shift", enabled).apply()
    }

    /** Selected agent first, then the rest in order (auto-shift order). */
    fun ordered(context: Context): List<AiAgent> {
        val selected = selectedName(context)
        return all.sortedByDescending { it.name == selected }
    }
}

/**
 * Local server on the phone: serves the workspace over HTTP on
 * localhost:8080. Real socket server, start/stop, request log.
 */
object LocalServer {
    const val PORT = 8080

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    @Volatile
    private var socket: ServerSocket? = null

    private fun addLog(line: String) {
        _log.value = (_log.value + line).takeLast(100)
    }

    @Synchronized
    fun start(context: Context): Boolean {
        if (_running.value) return true
        val root = DevWorkspace.dir(context.applicationContext)
        return try {
            val server = ServerSocket(PORT)
            socket = server
            _running.value = true
            addLog("Server started")
            addLog("Listening on port $PORT")
            thread(isDaemon = true, name = "fastai-local-server") {
                while (!server.isClosed) {
                    try {
                        val client = server.accept()
                        thread(isDaemon = true) { handle(client, root) }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
            true
        } catch (e: Exception) {
            addLog("Failed: ${e.message}")
            false
        }
    }

    @Synchronized
    fun stop() {
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        if (_running.value) addLog("Server stopped")
        _running.value = false
    }

    private fun handle(client: java.net.Socket, root: File) {
        try {
            client.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            var path = if (parts.size >= 2) parts[1] else "/"
            path = URLDecoder.decode(path.substringBefore("?"), "UTF-8")
            if (path == "/" || path.isBlank()) path = "/index.html"
            // Stay inside the workspace: no path traversal.
            val file = File(root, path.removePrefix("/")).canonicalFile
            val out = client.getOutputStream()
            if (!file.path.startsWith(root.canonicalPath) || !file.isFile) {
                val body = "404 Not Found".toByteArray()
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                out.write(body)
                addLog("GET $path 404")
            } else {
                val bytes = file.readBytes()
                val mime = when (file.extension.lowercase()) {
                    "html" -> "text/html; charset=utf-8"
                    "css" -> "text/css"
                    "js" -> "application/javascript"
                    "json" -> "application/json"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "svg" -> "image/svg+xml"
                    else -> "text/plain; charset=utf-8"
                }
                out.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: $mime\r\n" +
                        "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n")
                        .toByteArray()
                )
                out.write(bytes)
                addLog("GET $path 200")
            }
            out.flush()
        } catch (_: Exception) {
            // Client went away — nothing to do.
        } finally {
            try { client.close() } catch (_: Exception) { }
        }
    }
}
