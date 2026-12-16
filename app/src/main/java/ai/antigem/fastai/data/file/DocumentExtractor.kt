package ai.antigem.fastai.data.file

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

data class ExtractedDocument(
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val textContent: String,
    val lineCount: Int,
    val wordCount: Int
)

class DocumentExtractor(private val context: Context) {

    suspend fun extractFromUri(uri: Uri): Result<ExtractedDocument> = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            var fileName = "document.txt"
            var fileSize = 0L

            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex != -1) fileName = cursor.getString(nameIndex) ?: "document.txt"
                    if (sizeIndex != -1) fileSize = cursor.getLong(sizeIndex)
                }
            }

            val mimeType = contentResolver.getType(uri) ?: "text/plain"

            // Read text safely with size safeguard (max 1MB to prevent OOM)
            val inputStream = contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(Exception("Could not open file input stream"))

            val reader = BufferedReader(InputStreamReader(inputStream))
            val sb = java.lang.StringBuilder()
            var line: String?
            var lines = 0
            val maxBytes = 1024 * 1024 // 1 MB text limit

            // Close in a finally: previously the streams were only closed on
            // the success path, so a read error leaked the open stream.
            // (Closing the reader also closes the underlying input stream.)
            try {
                while (reader.readLine().also { line = it } != null) {
                    if (sb.length > maxBytes) {
                        sb.append("\n... [Document truncated for optimal AI processing] ...")
                        break
                    }
                    sb.append(line).append("\n")
                    lines++
                }
            } finally {
                try {
                    reader.close()
                } catch (_: Exception) {}
            }

            val text = sb.toString()
            val words = text.split(Regex("\\s+")).count { it.isNotBlank() }

            Result.success(
                ExtractedDocument(
                    fileName = fileName,
                    fileSize = fileSize,
                    mimeType = mimeType,
                    textContent = text,
                    lineCount = lines,
                    wordCount = words
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
