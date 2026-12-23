package dev.wearhub.bridge

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/** The one folder the user picked. Claude can list, read and add files here; never change or delete. */
class SharedFolder(private val context: Context) {
    private val prefs = context.getSharedPreferences("bridge", Context.MODE_PRIVATE)

    private val root: DocumentFile?
        get() = prefs.getString("folder", null)
            ?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) }
            ?.takeIf { it.canRead() }

    val name: String? get() = root?.name

    fun choose(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(uri, flags)
        prefs.edit().putString("folder", uri.toString()).apply()
    }

    private fun find(path: String): DocumentFile {
        val parts = requireNotNull(Rules.path(path)) { "That path isn't allowed" }
        var at = checkNotNull(root) { "No shared folder has been chosen on the phone" }
        for (p in parts) at = requireNotNull(at.findFile(p)) { "Not found: $path" }
        return at
    }

    fun list(path: String): JSONObject {
        val dir = find(path)
        require(dir.isDirectory) { "Not a folder: $path" }
        val all = dir.listFiles()
        val rows = JSONArray()
        all.take(200).forEach {
            rows.put(JSONObject().put("name", it.name).put("folder", it.isDirectory).put("bytes", it.length()))
        }
        return JSONObject().put("items", rows).put("total", all.size)
    }

    fun read(path: String, offset: Long): JSONObject {
        require(offset >= 0) { "Bad offset" }
        val file = find(path)
        require(file.isFile) { "Not a file: $path" }
        val input = checkNotNull(context.contentResolver.openInputStream(file.uri)) { "Couldn't open the file" }
        input.use {
            var left = offset
            while (left > 0) {
                val n = it.skip(left)
                if (n <= 0) break
                left -= n
            }
            val buffer = ByteArray(Rules.MAX_READ_BYTES)
            var size = 0
            while (size < buffer.size) {
                val n = it.read(buffer, size, buffer.size - size)
                if (n < 0) break
                size += n
            }
            return JSONObject().put("bytes", file.length()).put("offset", offset)
                .put("data_b64", Base64.getEncoder().encodeToString(buffer.copyOf(size)))
        }
    }

    /** Adds a new file. Refuses if the name is taken, so nothing is ever overwritten. */
    fun add(path: String, data: ByteArray): JSONObject {
        require(data.size <= Rules.MAX_ADD_BYTES) { "The file is too big" }
        val parts = Rules.path(path)
        require(!parts.isNullOrEmpty()) { "That path isn't allowed" }
        val dir = find(parts.dropLast(1).joinToString("/"))
        require(dir.findFile(parts.last()) == null) { "A file with that name already exists" }
        val file = checkNotNull(dir.createFile("application/octet-stream", parts.last())) { "Couldn't create the file" }
        checkNotNull(context.contentResolver.openOutputStream(file.uri)) { "Couldn't write the file" }
            .use { it.write(data) }
        return JSONObject().put("added", file.name).put("bytes", data.size)
    }
}
