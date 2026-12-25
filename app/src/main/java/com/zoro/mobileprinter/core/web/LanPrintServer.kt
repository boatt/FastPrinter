package com.zoro.mobileprinter.core.web

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.util.Log
import com.zoro.mobileprinter.R
import com.zoro.mobileprinter.core.driver.DriverRegistry
import com.zoro.mobileprinter.core.i18n.AppLanguage
import com.zoro.mobileprinter.core.i18n.LocaleHelper
import com.zoro.mobileprinter.core.model.ColorMode
import com.zoro.mobileprinter.core.model.ConnectionType
import com.zoro.mobileprinter.core.model.DocumentType
import com.zoro.mobileprinter.data.db.PrintJobEntity
import com.zoro.mobileprinter.data.repository.PrintJobRepository
import com.zoro.mobileprinter.service.PrintForegroundService
import com.zoro.mobileprinter.service.PrintQueueScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 手机本地的极简局域网 HTTP 打印服务。
 *
 * 开启后在同一 Wi-Fi 下的电脑 / 平板 / 其他手机浏览器打开地址，
 * 选择照片或 PDF 提交到 /print，文件落到 App 私有目录后直接入队到现有打印链路。
 * 不依赖电脑、服务器或外网。
 */
@Singleton
class LanPrintServer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val jobRepository: PrintJobRepository,
    private val driverRegistry: DriverRegistry,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _address = MutableStateFlow<String?>(null)
    val address: StateFlow<String?> = _address.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    /** 同步启动，返回实际监听的端口；失败返回 null 并更新 lastError。 */
    fun start(): Int? {
        if (serverSocket != null && _running.value) return serverSocket?.localPort
        _lastError.value = null
        val socket = runCatching {
            var lastException: IOException? = null
            for (port in 8080..8089) {
                try {
                    return@runCatching ServerSocket(port, 8, InetAddress.getByName("0.0.0.0"))
                } catch (e: IOException) {
                    lastException = e
                }
            }
            throw lastException ?: IOException("没有可用端口")
        }.onFailure {
            _lastError.value = "无法启动网页服务：${it.message}"
            Log.e(TAG, "start failed", it)
        }.getOrNull() ?: return null

        pruneOldUploads()
        serverSocket = socket
        _address.value = LanAddress.displayAddress(context, socket.localPort)
        _running.value = true
        scope.launch { acceptLoop(socket) }
        Log.i(TAG, "LAN print server listening on ${socket.localPort}, address=${_address.value}")
        return socket.localPort
    }

    /** Wi-Fi 重连或 IP 变化后刷新对外显示的地址（监听 socket 绑定 0.0.0.0，无需重建）。 */
    fun refreshAddress(): String? {
        if (!_running.value) return null
        val port = serverSocket?.localPort ?: return null
        val updated = LanAddress.displayAddress(context, port)
        _address.value = updated
        return updated
    }

    /** 清理 7 天前的网页上传缓存，避免长期占用手机空间。 */
    private fun pruneOldUploads() {
        val dir = File(context.filesDir, "web_uploads")
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }

    /** 由前台服务在无法前台化时回传错误，供设置弹窗展示。 */
    fun reportError(message: String) {
        _lastError.value = message
    }

    fun stop() {
        serverSocket?.close()
        serverSocket = null
        _running.value = false
        _address.value = null
        Log.i(TAG, "LAN print server stopped")
    }

    private suspend fun acceptLoop(socket: ServerSocket) {
        while (_running.value && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (e: SocketException) {
                break
            } catch (e: IOException) {
                Log.w(TAG, "accept failed", e)
                continue
            }
            scope.launch { handleClient(client) }
        }
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching {
                client.soTimeout = 30_000
                val input = BufferedInputStream(client.getInputStream())
                val output = client.getOutputStream()
                val requestLine = readLine(input, MAX_HEADER_BYTES) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeResponse(output, 400, "text/plain; charset=utf-8", "Bad Request")
                    return
                }
                val method = parts[0].uppercase(Locale.ROOT)
                val path = parts[1].substringBefore('?')

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input, MAX_HEADER_BYTES) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] =
                            line.substring(colon + 1).trim()
                    }
                }

                val requestLang = preferredLanguage(headers["accept-language"])
                when {
                    method == "GET" && path == "/" -> {
                        val html = INDEX_HTML
                            .replace("/*I18N*/", webI18nJson())
                            .replace("/*LANG_OPTIONS*/", langOptionsJson())
                        writeResponse(output, 200, "text/html; charset=utf-8", html)
                    }

                    method == "GET" && path == "/status" -> {
                        val json = "{\"ok\":true,\"address\":\"${_address.value.orEmpty()}\"}"
                        writeResponse(output, 200, "application/json; charset=utf-8", json)
                    }

                    method == "POST" && path == "/print" -> handlePrint(input, output, headers, requestLang)

                    else -> writeResponse(output, 404, "text/plain; charset=utf-8", "Not Found")
                }
            }.onFailure {
                Log.w(TAG, "client handling failed", it)
            }
        }
    }

    private suspend fun handlePrint(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        headerLang: String,
    ) {
        val contentType = headers["content-type"].orEmpty()
        val boundary = parseBoundary(contentType)
        if (boundary == null) {
            writeError(output, 400, headerLang, R.string.web_err_upload)
            return
        }
        val length = headers["content-length"]?.toLongOrNull() ?: -1L
        if (length <= 0L) {
            writeError(output, 411, headerLang, R.string.web_err_length)
            return
        }
        if (length > MAX_BODY_BYTES) {
            writeError(output, 413, headerLang, R.string.web_err_too_large)
            return
        }
        val expected = length.toInt()
        val body = ByteArray(expected)
        var offset = 0
        while (offset < expected) {
            val read = input.read(body, offset, expected - offset)
            if (read < 0) break
            offset += read
        }
        if (offset < expected) {
            writeError(output, 400, headerLang, R.string.web_err_incomplete)
            return
        }

        val parts = parseMultipart(body, boundary)
        val lang = parts.firstOrNull { it.name == "lang" }?.text()?.trim()
            ?.takeIf { AppLanguage.fromTag(it) != AppLanguage.ZH_CN || it.equals("zh-CN", true) }
            ?: headerLang
        val filePart = parts.firstOrNull { it.fileName != null }
        if (filePart == null || filePart.data.isEmpty()) {
            writeError(output, 400, lang, R.string.web_err_no_file)
            return
        }
        val fileName = sanitizeFileName(filePart.fileName!!)
        val type = detectDocumentType(fileName, filePart.contentType)
        if (type == null) {
            writeError(output, 415, lang, R.string.web_err_type)
            return
        }
        val monochrome = parts.firstOrNull { it.name == "color" }?.text()?.trim() != "color"
        val copies = parts.firstOrNull { it.name == "copies" }?.text()?.trim()?.toIntOrNull()
            ?.coerceIn(1, 20) ?: 1

        val uploadDir = File(context.filesDir, "web_uploads").apply { mkdirs() }
        val saved = File(
            uploadDir,
            "web_${System.currentTimeMillis()}_${(0..9999).random()}_$fileName",
        )
        saved.writeBytes(filePart.data)

        val job = PrintJobEntity(
            fileName = fileName,
            fileUri = Uri.fromFile(saved).toString(),
            fileType = type.name,
            connectionType = ConnectionType.USB_OTG.name,
            protocol = driverRegistry.protocolForCurrentDevice().name,
            copies = copies,
            colorMode = if (monochrome) ColorMode.MONOCHROME.name else ColorMode.COLOR.name,
            grayscale = monochrome,
        )
        val jobId = runCatching { jobRepository.insert(job) }
            .onFailure {
                saved.delete()
                Log.e(TAG, "insert job failed", it)
                writeError(output, 500, lang, R.string.web_err_save)
                return
            }.getOrThrow()

        // 复用当前打印队列与前台服务，网页上传与手机本地打印完全同一条链路
        runCatching {
            PrintForegroundService.start(context)
        }.onFailure {
            // 锁屏时被系统临时限制后台启动 FGS，任务已落库，交给 WorkManager 补发
            Log.w(TAG, "start print service deferred", it)
            PrintQueueScheduler.scheduleRetry(context)
        }
        Log.i(TAG, "web upload queued: job=$jobId file=$fileName bytes=${filePart.data.size}")
        writeJson(
            output,
            200,
            "{\"ok\":true,\"jobId\":$jobId,\"fileName\":\"${jsonEscape(fileName)}\",\"bytes\":${filePart.data.size}}",
        )
    }

        /** 网页与 Android 共用同一套字符串资源，保证 17 种语言文案一致。 */
    private fun webI18nJson(): String = buildString {
            append('{')
            AppLanguage.entries.forEachIndexed { li, lang ->
                if (li > 0) append(',')
                append(jsonStr(lang.tag)).append(':', '{')
                val ctx = LocaleHelper.apply(context.applicationContext, lang.tag)
                WEB_STRINGS.entries.forEachIndexed { ki, (key, resId) ->
                    if (ki > 0) append(',')
                    val text = ctx.getString(resId)
                        .replace("%1\$d", "%d").replace("%2\$d", "%d")
                        .replace("%1\$s", "%s").replace("%2\$s", "%s")
                    append(jsonStr(key)).append(':').append(jsonStr(text))
                }
                append('}')
            }
            append('}')
        }

    private fun langOptionsJson(): String = buildString {
            append('[')
            AppLanguage.entries.forEachIndexed { i, lang ->
                if (i > 0) append(',')
                append("{\"tag\":").append(jsonStr(lang.tag))
                    .append(",\"name\":").append(jsonStr(lang.displayName)).append('}')
            }
            append(']')
        }

    private fun jsonStr(value: String): String = buildString {
            append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
            append('"')
        }

    private fun preferredLanguage(header: String?): String {
            if (header.isNullOrBlank()) return AppLanguage.ZH_CN.tag
            val preferred = header.split(',')
                .map { it.substringBefore(';').trim().lowercase(Locale.ROOT) }
                .filter { it.isNotBlank() }
            for (candidate in preferred) {
                val exact = AppLanguage.entries.firstOrNull { it.tag.lowercase(Locale.ROOT) == candidate }
                if (exact != null) return exact.tag
                val base = candidate.substringBefore('-')
                val byBase = AppLanguage.entries.firstOrNull { it.tag.substringBefore('-').lowercase(Locale.ROOT) == base }
                if (byBase != null) return byBase.tag
            }
            return AppLanguage.ZH_CN.tag
        }

    private fun writeError(output: OutputStream, code: Int, langTag: String, @androidx.annotation.StringRes resId: Int) {
            val ctx = LocaleHelper.apply(context.applicationContext, langTag)
            val message = jsonStr(ctx.getString(resId))
            writeJson(output, code, "{\"ok\":false,\"error\":$message}")
        }

    private fun writeJson(output: OutputStream, code: Int, json: String) {
        writeResponse(output, code, "application/json; charset=utf-8", json)
    }

    private fun writeResponse(output: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            411 -> "Length Required"
            413 -> "Payload Too Large"
            415 -> "Unsupported Media Type"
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

    /** 逐字节读 CRLF 行，避免 BufferedReader 预读消耗掉 multipart 二进制请求体。 */
    private fun readLine(input: BufferedInputStream, maxBytes: Int): String? {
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

    private data class Part(
        val name: String?,
        val fileName: String?,
        val contentType: String?,
        val data: ByteArray,
    ) {
        fun text(): String = String(data, StandardCharsets.UTF_8)
    }

    private fun parseBoundary(contentType: String): String? {
        val regex = Regex("boundary=(?:\"([^\"]+)\"|([^;\\s]+))", RegexOption.IGNORE_CASE)
        val match = regex.find(contentType) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { null }
    }

    private fun parseMultipart(body: ByteArray, boundary: String): List<Part> {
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
        val regex = Regex("$attr=(?:\"([^\"]*)\"|([^;\\s]+))", RegexOption.IGNORE_CASE)
        val match = regex.find(headers) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { null }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\x00-\\x1f<>:\"|?*]"), "_")
            .trim()
            .take(80)
        return cleaned.ifEmpty { "print.jpg" }
    }

    private fun detectDocumentType(fileName: String, mime: String?): DocumentType? {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") ||
                mime?.startsWith("image/") == true -> DocumentType.IMAGE
            ext == "pdf" || mime == "application/pdf" -> DocumentType.PDF
            ext == "txt" || mime?.startsWith("text/") == true -> DocumentType.TEXT
            else -> null
        }
    }

    private fun jsonEscape(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")

    companion object {
        private const val TAG = "LanPrintServer"
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 21L * 1024 * 1024

        private val WEB_STRINGS: Map<String, Int> = linkedMapOf(
            "title" to R.string.web_page_title,
            "sub" to R.string.web_page_sub,
            "pick" to R.string.web_pick,
            "dropHint" to R.string.web_drop_hint,
            "selected" to R.string.web_selected,
            "color" to R.string.web_color,
            "mono" to R.string.web_mono,
            "colored" to R.string.web_colored,
            "copies" to R.string.web_copies,
            "copyN" to R.string.web_copy_n,
            "start" to R.string.web_start,
            "tip" to R.string.web_tip,
            "sending" to R.string.web_sending,
            "uploadFail" to R.string.web_upload_fail,
            "networkFail" to R.string.web_network_fail,
            "failedList" to R.string.web_failed_list,
            "success" to R.string.web_success,
            "language" to R.string.web_language,
            "errUpload" to R.string.web_err_upload,
            "errLength" to R.string.web_err_length,
            "errTooLarge" to R.string.web_err_too_large,
            "errIncomplete" to R.string.web_err_incomplete,
            "errNoFile" to R.string.web_err_no_file,
            "errType" to R.string.web_err_type,
            "errSave" to R.string.web_err_save,
        )

        private val INDEX_HTML = """
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>快印 · 网页打印</title>
<style>
*{box-sizing:border-box}
body{margin:0;background:#F4F8F7;color:#132A24;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;padding:24px 16px 48px}
.wrap{max-width:560px;margin:0 auto}
.head{display:flex;align-items:center;gap:12px;margin-bottom:18px}
.logo{width:46px;height:46px;flex:none;border-radius:14px;background:#1F9D6B;color:#fff;display:flex;align-items:center;justify-content:center;font-size:24px;font-weight:700}
.titlebox{flex:1;min-width:0}
h1{font-size:24px;margin:0;line-height:1.2}
.sub{font-size:13px;color:#6B817A;margin-top:3px}
.lang{max-width:132px;padding:8px 6px;border:1px solid #D7E5DF;border-radius:10px;background:#fff;color:#132A24;font-size:12px}
.card{background:#fff;border-radius:22px;padding:22px;margin-bottom:14px;box-shadow:0 2px 12px rgba(19,42,36,.04)}
.drop{border:2px dashed #B2E8D4;border-radius:16px;background:#F2FBF7;padding:34px 16px;text-align:center;cursor:pointer;transition:.15s}
.drop:hover,.drop.over{background:#E4F6ED;border-color:#1F9D6B}
.drop .big{font-size:40px;line-height:1}
.drop .t1{font-size:17px;font-weight:600;margin-top:10px}
.drop .t2{font-size:13px;color:#6B817A;margin-top:6px}
input[type=file]{display:none}
.row{display:flex;align-items:center;justify-content:space-between;margin:18px 0 8px;font-size:15px;font-weight:600}
.chips{display:flex;gap:8px}
.chip{flex:1;padding:11px 0;text-align:center;border-radius:12px;background:#E8EFED;color:#132A24;font-size:14px;font-weight:600;cursor:pointer;user-select:none}
.chip.on{background:#1F9D6B;color:#fff}
.btn{width:100%;margin-top:18px;padding:16px;border:0;border-radius:16px;background:#1F9D6B;color:#fff;font-size:17px;font-weight:700;cursor:pointer}
.btn:disabled{background:#A8C9BC;cursor:default}
.bar{height:8px;border-radius:8px;background:#E8EFED;overflow:hidden;margin-top:14px;display:none}
.bar i{display:block;height:100%;width:0;background:#1F9D6B;transition:width .2s}
.msg{margin-top:14px;padding:12px 14px;border-radius:12px;font-size:14px;display:none;line-height:1.5}
.msg.ok{display:block;background:#E7F6EE;color:#136F4C}
.msg.err{display:block;background:#FDECEC;color:#B53C3C}
.tip{font-size:13px;color:#6B817A;line-height:1.7;margin:12px 2px 0}
</style>
</head>
<body>
<div class="wrap">
  <div class="head">
    <div class="logo">印</div>
    <div class="titlebox"><h1 data-i18n="title"></h1><div class="sub" data-i18n="sub"></div></div>
    <select class="lang" id="lang" title="Language"></select>
  </div>
  <div class="card">
    <div class="drop" id="drop">
      <div class="big">＋</div>
      <div class="t1" id="pickLabel"></div>
      <div class="t2" data-i18n="dropHint"></div>
    </div>
    <input type="file" id="file" accept="image/*,.pdf,.txt" multiple>
    <div class="row"><span data-i18n="color"></span></div>
    <div class="chips" id="colorRow">
      <div class="chip on" data-v="mono" data-i18n="mono"></div>
      <div class="chip" data-v="color" data-i18n="colored"></div>
    </div>
    <div class="row"><span data-i18n="copies"></span></div>
    <div class="chips" id="copiesRow">
      <div class="chip on" data-v="1" data-copies="1"></div>
      <div class="chip" data-v="2" data-copies="2"></div>
      <div class="chip" data-v="3" data-copies="3"></div>
    </div>
    <button class="btn" id="go" disabled></button>
    <div class="bar" id="bar"><i id="barIn"></i></div>
    <div class="msg" id="msg"></div>
  </div>
  <div class="tip" data-i18n="tip"></div>
</div>
<script>
var I18N = /*I18N*/;
var LANGS = /*LANG_OPTIONS*/;
var files=[], color='mono', copies='1';
var fileInput=document.getElementById('file'), drop=document.getElementById('drop'),
    pickLabel=document.getElementById('pickLabel'), go=document.getElementById('go'),
    msg=document.getElementById('msg'), bar=document.getElementById('bar'), barIn=document.getElementById('barIn'),
    langSel=document.getElementById('lang');
function t(key){return (I18N[lang]&&I18N[lang][key])||I18N['zh-CN'][key]||key;}
function matchBrowser(){
  var b=(navigator.language||'').toLowerCase();
  var exact=LANGS.filter(function(x){return x.tag.toLowerCase()===b;})[0];
  if(exact)return exact.tag;
  var base=b.split('-')[0];
  var byBase=LANGS.filter(function(x){return x.tag.toLowerCase().split('-')[0]===base;})[0];
  return byBase?byBase.tag:'zh-CN';
}
var lang=localStorage.getItem('fastprinter_lang')||matchBrowser();
LANGS.forEach(function(x){
  var o=document.createElement('option');o.value=x.tag;o.textContent=x.name;langSel.appendChild(o);
});
function applyLang(tag){
  lang=I18N[tag]?tag:'zh-CN';
  localStorage.setItem('fastprinter_lang',lang);
  document.documentElement.lang=lang;
  document.title=t('title');
  document.querySelectorAll('[data-i18n]').forEach(function(el){el.textContent=t(el.getAttribute('data-i18n'));});
  document.querySelectorAll('[data-copies]').forEach(function(el){el.textContent=t('copyN').replace('%d',el.getAttribute('data-copies'));});
  go.textContent=t('start');
  langSel.value=lang;
  setFiles(files);
}
langSel.onchange=function(){applyLang(langSel.value)};
function setFiles(list){
  files=Array.prototype.slice.call(list||[]);
  pickLabel.textContent=files.length ? t('selected').replace('%d',files.length).replace('%s',files.map(function(f){return f.name}).join(', ')) : t('pick');
  go.disabled=files.length===0;
  msg.className='msg';
}
fileInput.onchange=function(){setFiles(fileInput.files)};
drop.onclick=function(){fileInput.click()};
drop.ondragover=function(e){e.preventDefault();drop.classList.add('over')};
drop.ondragleave=function(){drop.classList.remove('over')};
drop.ondrop=function(e){e.preventDefault();drop.classList.remove('over');setFiles(e.dataTransfer.files)};
function bindChips(id,cb){
  document.querySelectorAll('#'+id+' .chip').forEach(function(el){
    el.onclick=function(){
      document.querySelectorAll('#'+id+' .chip').forEach(function(x){x.classList.remove('on')});
      el.classList.add('on');cb(el.getAttribute('data-v'));
    };
  });
}
bindChips('colorRow',function(v){color=v});
bindChips('copiesRow',function(v){copies=v});
function uploadOne(f){
  return new Promise(function(resolve,reject){
    var fd=new FormData();
    fd.append('file',f);fd.append('color',color);fd.append('copies',copies);fd.append('lang',lang);
    var xhr=new XMLHttpRequest();
    xhr.open('POST','/print');
    xhr.upload.onprogress=function(e){
      if(e.lengthComputable){barIn.style.width=Math.round(e.loaded/e.total*100)+'%';}
    };
    xhr.onload=function(){
      var data={};try{data=JSON.parse(xhr.responseText)}catch(e){}
      if(xhr.status===200 && data.ok){resolve(data.fileName||f.name)}
      else{reject(new Error(data.error||t('uploadFail').replace('%d',xhr.status)))}
    };
    xhr.onerror=function(){reject(new Error(t('networkFail')))};
    xhr.send(fd);
  });
}
go.onclick=function(){
  go.disabled=true;bar.style.display='block';barIn.style.width='0%';
  msg.className='msg';msg.textContent=t('sending');
  var done=[],failed=[],i=0;
  function next(){
    if(i>=files.length){
      bar.style.display='none';go.disabled=false;
      if(failed.length){msg.className='msg err';msg.textContent=t('failedList').replace('%s',failed.join('; '))}
      else{msg.className='msg ok';msg.textContent=t('success').replace('%d',done.length).replace('%s',done.join(', '))}
      return;
    }
    var f=files[i++];
    uploadOne(f).then(function(name){done.push(name);next()}).catch(function(e){failed.push(f.name+' ('+e.message+')');next()});
  }
  next();
};
applyLang(lang);
</script>
</body>
</html>
""".trimIndent()
    }
}

/** 获取手机在局域网中的 IPv4 地址，优先 Wi-Fi 网卡。 */
object LanAddress {
    fun localIp(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            @Suppress("DEPRECATION")
            val wifiNetworks = cm.allNetworks.filter { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            for (network in wifiNetworks + listOfNotNull(cm.activeNetwork)) {
                val address = cm.getLinkProperties(network)?.linkAddresses
                    ?.mapNotNull { it.address as? Inet4Address }
                    ?.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                if (address != null) return address.hostAddress
            }
        }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        val ip = wm?.connectionInfo?.ipAddress ?: return null
        if (ip == 0) return null
        return String.format(
            Locale.ROOT,
            "%d.%d.%d.%d",
            ip and 0xFF, ip shr 8 and 0xFF, ip shr 16 and 0xFF, ip shr 24 and 0xFF,
        )
    }

    fun displayAddress(context: Context, port: Int): String? {
        val ip = localIp(context) ?: return null
        return "http://$ip:$port"
    }
}
