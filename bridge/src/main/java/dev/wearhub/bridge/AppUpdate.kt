package dev.wearhub.bridge

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads a release of either app and checks it. Android's own installer then asks the user. */
object AppUpdate {
    private const val MAX_BYTES = 60L * 1024 * 1024

    fun download(context: Context, app: String, tag: String, sha256: String): Intent {
        val url = requireNotNull(Rules.updateUrl(app, tag, sha256)) { "Bad app name, version or checksum" }
        val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "$app.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            check(c.responseCode == 200) { "Download failed (${c.responseCode})" }
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        check(total <= MAX_BYTES) { "The download is too big" }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != sha256) {
            file.delete()
            error("The download doesn't match its checksum, so it was deleted")
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
