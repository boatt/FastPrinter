package com.zoro.mobileprinter.core.peer

import com.zoro.mobileprinter.core.model.DocumentType
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** 手机互传用的轻量 HTTP/multipart 工具（与网页打印端口完全独立）。 */
object PeerHttp {

    data class Part(
        val name: String?,
        val fileName: String?,
        val contentType: String?,
        val data: ByteArray,
    ) {
        fun text(): String = String(data, StandardCharsets.UTF_8)
    }

    data class MultipartBody(val contentType: String, val bytes: ByteArray)

    fun parseBoundary(contentType: String): String? {
        val regex = Regex("boundary=(?:\"([^\"]+)\"|([^;\\s]+))", RegexOption.IGNORE_CASE)
        val match = regex.find(contentType) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { null }
    }

    /** 逐字节读 CRLF 行，避免 BufferedReader 预读消耗掉 multipart 二进制请求体。 */
    fun readLine(input: BufferedInputStream, maxBytes: Int): String? {
        val buffer = ByteArray(maxBytes)
        var count = 0
        while (true) {
            val b = input.read()
            if (b < 0) return if (count == 0) null else String(buffer, 0, count, StandardCharsets.ISO_8859_1)
            if (count >= buffer.size) return null
            if (b == '\n'.code) {
                if (count > 0 && buffer[count - 1] == '\r'.code.toByte()) count--
                return String(buffer, 0, count, StandardCharsets.ISO_8859_1)
            }
            buffer[count++] = b.toByte()
        }
    }

    fun parseMultipart(body: ByteArray, boundary: String): List<Part> {
        val startDelimiter = "--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val nextDelimiter = "\r\n--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        val headerSep = "\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1)
        var pos = indexOf(body, startDelimiter, 0)
        if (pos < 0) return emptyList()
        pos += startDelimiter.size
        if (pos + 1 < body.size && body[pos] == '\r'.code.toByte() && body[pos + 1] == '\n'.code.toByte()) {
            pos += 2
        }

        val result = mutableListOf<Part>()
        while (pos < body.size) {
            val next = indexOf(body, nextDelimiter, pos)
            val end = if (next < 0) body.size else next
            val sectionEnd = if (end - pos >= 2 && body[end - 2] == '\r'.code.toByte() &&
                body[end - 1] == '\n'.code.toByte()
            ) end - 2 else end
            if (sectionEnd > pos) {
                val section = body.copyOfRange(pos, sectionEnd)
                val sep = indexOf(section, headerSep, 0)
                if (sep >= 0) {
                    val headers = String(section, 0, sep, StandardCharsets.ISO_8859_1)
                    val data = section.copyOfRange(sep + headerSep.size, section.size)
                    val name = extractAttr(headers, "name")
                    val rawFileName = extractAttr(headers, "filename*")
                        ?.takeIf { it.startsWith("UTF-8''", ignoreCase = true) }
                        ?.substringAfter("''")
                        ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                        ?: extractAttr(headers, "filename")
                    val mimeLine = headers.lineSequence()
                        .firstOrNull { it.startsWith("Content-Type:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()
                    result.add(Part(name, rawFileName, mimeLine, data))
                }
            }
            if (next < 0) break
            pos = next + nextDelimiter.size
            if (pos + 1 < body.size && body[pos] == '-'.code.toByte() && body[pos + 1] == '-'.code.toByte()) break
            if (pos + 1 < body.size && body[pos] == '\r'.code.toByte() && body[pos + 1] == '\n'.code.toByte()) {
                pos += 2
            }
        }
        return result
    }

    /** 构造 multipart/form-data（文件放最后一个字段，便于逐字节流式读取）。 */
    fun buildMultipart(
        fields: Map<String, String>,
        fileField: String,
        fileName: String,
        fileBytes: ByteArray,
        fileContentType: String,
    ): MultipartBody {
        val boundary = "kuaiyin-${System.currentTimeMillis()}-${(0..999999).random()}"
        val out = java.io.ByteArrayOutputStream()
        fun writeAscii(value: String) = out.write(value.toByteArray(StandardCharsets.ISO_8859_1))
        fields.forEach { (key, value) ->
            writeAscii("--$boundary\r\n")
            writeAscii("Content-Disposition: form-data; name=\"$key\"\r\n\r\n")
            out.write(value.toByteArray(StandardCharsets.UTF_8))
            writeAscii("\r\n")
        }
        val asciiName = fileName.replace(Regex("[^\\x20-\\x7e]"), "_").replace("\"", "_")
        val encodedName = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        writeAscii("--$boundary\r\n")
        writeAscii(
            "Content-Disposition: form-data; name=\"$fileField\"; filename=\"$asciiName\"; " +
                "filename*=UTF-8''$encodedName\r\n",
        )
        writeAscii("Content-Type: $fileContentType\r\n\r\n")
        out.write(fileBytes)
        writeAscii("\r\n--$boundary--\r\n")
        return MultipartBody("multipart/form-data; boundary=$boundary", out.toByteArray())
    }

    fun writeResponse(output: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            411 -> "Length Required"
            413 -> "Payload Too Large"
            415 -> "Unsupported Media Type"
            503 -> "Service Unavailable"
            else -> "Error"
        }
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(header.toByteArray(StandardCharsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    fun writeJson(output: OutputStream, code: Int, json: String) =
        writeResponse(output, code, "application/json; charset=utf-8", json)

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1f<>:\"|?*]"), "_")
            .trim()
            .take(80)
        return cleaned.ifEmpty { "print.jpg" }
    }

    fun detectDocumentType(fileName: String, mime: String?): DocumentType? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") ||
                mime?.startsWith("image/") == true -> DocumentType.IMAGE
            ext == "pdf" || mime == "application/pdf" -> DocumentType.PDF
            ext == "txt" || mime?.startsWith("text/") == true -> DocumentType.TEXT
            else -> null
        }
    }

    fun jsonEscape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty() || from > haystack.size - needle.size) return -1
        outer@ for (i in from..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun extractAttr(headers: String, attr: String): String? {
        val regex = Regex("${Regex.escape(attr)}=(?:\"([^\"]*)\"|([^;\\s]+))", RegexOption.IGNORE_CASE)
        val match = regex.find(headers) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { null }
    }
}
