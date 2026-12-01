package moe.matsuri.nb4a.utils

import android.content.Context
import android.content.Intent
import android.util.AtomicFile
import android.util.Log
import androidx.core.content.FileProvider
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.use
import io.nekohasekai.sagernet.utils.CrashHandler
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

private val sensitiveAssignment = Regex(
    """(?i)(["']?\b(?:password|token|secret|private[_-]?key|pre[_-]?shared[_-]?key|psk|uuid)\b["']?\s*[:=]\s*)(?:"[^"]*"|'[^']*'|[^\s,}\]]+)"""
)
private val bearerCredential = Regex("""(?i)(\bBearer\s+)[^\s,;]+""")
private val uriCredential = Regex("""(?i)([a-z][a-z0-9+.-]*://)[^/@\s]+@""")

internal fun redactSensitiveText(raw: String, knownSecrets: List<String>): String {
    var text = raw
    for (secret in knownSecrets.filter { it.isNotBlank() }) {
        text = text.replace(secret, "[REDACTED]")
    }
    text = sensitiveAssignment.replace(text) { match ->
        match.groupValues[1] + "[REDACTED]"
    }
    text = bearerCredential.replace(text) { match ->
        match.groupValues[1] + "[REDACTED]"
    }
    return uriCredential.replace(text) { match ->
        match.groupValues[1] + "[REDACTED]@"
    }
}

object SendLog {
    private const val CONNECTION_FAILURE_LOG = "last-connection-failure.log"
    // Create full log and send
    fun sendLog(context: Context, title: String) {
        val logFile = File.createTempFile(
            "$title ",
            ".log",
            File(app.cacheDir, "log").also { it.mkdirs() })

        var report = CrashHandler.buildReportHeader()

        report += "Logcat: \n\n"

        logFile.writeText(report)

        try {
            val systemLog = Runtime.getRuntime().exec(arrayOf("logcat", "-d"))
                .inputStream.use { it.readBytes() }
            logFile.appendBytes(redactSecrets(systemLog))
            logFile.appendText("\n")
        } catch (e: IOException) {
            Logs.w(e)
            logFile.appendText("Export logcat error: " + CrashHandler.formatThrowable(e))
        }

        logFile.appendText("\n")
        logFile.appendBytes(redactSecrets(getNekoLog(0)))

        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/x-log")
                    .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(
                        Intent.EXTRA_STREAM, FileProvider.getUriForFile(
                            context, BuildConfig.APPLICATION_ID + ".cache", logFile
                        )
                    ), context.getString(R.string.abc_shareactionprovider_share_with)
            )
        )
    }

    fun recordConnectionFailure(context: Context, throwable: Throwable) {
        val atomicFile = AtomicFile(File(context.filesDir, CONNECTION_FAILURE_LOG))
        var output: FileOutputStream? = null
        try {
            val stream = atomicFile.startWrite()
            output = stream
            val report = "Timestamp: ${System.currentTimeMillis()}\n\n" +
                redactSecrets(throwable.stackTraceToString())
            stream.write(report.toByteArray(Charsets.UTF_8))
            atomicFile.finishWrite(stream)
        } catch (e: Exception) {
            try {
                output?.let { atomicFile.failWrite(it) }
            } catch (cleanupError: Exception) {
                e.addSuppressed(cleanupError)
            }
            Log.e("SendLog", "Failed to persist connection failure trace", e)
        }
    }

    fun sendLastConnectionFailure(context: Context): Boolean {
        val atomicFile = AtomicFile(File(context.filesDir, CONNECTION_FAILURE_LOG))
        if (!atomicFile.baseFile.exists()) return false

        val failure = atomicFile.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
        val report = redactSecrets(
            CrashHandler.buildReportHeader() + "Last connection failure:\n\n" + failure
        )
        val logFile = File.createTempFile(
            "NB4A failure ",
            ".log",
            File(context.cacheDir, "log").also { it.mkdirs() }
        )
        logFile.writeText(report)

        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/x-log")
                    .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(
                        Intent.EXTRA_STREAM,
                        FileProvider.getUriForFile(
                            context, BuildConfig.APPLICATION_ID + ".cache", logFile
                        )
                    ),
                context.getString(R.string.abc_shareactionprovider_share_with)
            )
        )
        return true
    }

    private fun redactSecrets(raw: ByteArray): ByteArray =
        redactSecrets(String(raw, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)

    private fun redactSecrets(raw: String): String {
        val secrets = listOfNotNull(
            io.nekohasekai.sagernet.database.DataStore.localProxyAuthToken
                .takeIf { it.isNotBlank() },
            io.nekohasekai.sagernet.database.DataStore.clashApiSecret
                .takeIf { it.isNotBlank() },
        )
        return redactSensitiveText(raw, secrets)
    }

    // Get log bytes from neko.log
    fun getNekoLog(max: Long): ByteArray {
        return try {
            val file = File(
                SagerNet.application.cacheDir,
                "neko.log"
            )
            val len = file.length()
            val stream = FileInputStream(file)
            if (max in 1 until len) {
                stream.skip(len - max) // TODO string?
            }
            stream.use { it.readBytes() }
        } catch (e: Exception) {
            e.stackTraceToString().toByteArray()
        }
    }
}
