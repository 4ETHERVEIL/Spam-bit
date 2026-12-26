package com.tgsender.app

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("tg_sender_prefs", Context.MODE_PRIVATE)

    // ------------------------------------------------------------- Pengaturan

    var token by mutableStateOf(prefs.getString(KEY_TOKEN, "") ?: "")
        private set
    var chatId by mutableStateOf(prefs.getString(KEY_CHAT_ID, "") ?: "")
        private set

    sealed interface TestState {
        data object Idle : TestState
        data object Loading : TestState
        data class Success(val text: String) : TestState
        data class Error(val text: String) : TestState
    }

    var testState by mutableStateOf<TestState>(TestState.Idle)
        private set
    var detectedChats by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    data class DetectInfo(val text: String, val isError: Boolean)

    var detectInfo by mutableStateOf<DetectInfo?>(null)
        private set
    var isDetecting by mutableStateOf(false)
        private set

    fun updateToken(value: String) {
        val v = value.trim()
        if (v == token) return
        token = v
        prefs.edit().putString(KEY_TOKEN, v).apply()
        testState = TestState.Idle
        detectInfo = null
        detectedChats = emptyList()
        if (pollingEnabled) {
            // Token berubah: hentikan polling agar koneksi berikutnya memakai token baru.
            stopPolling()
            addLog(LogLevel.WARN, "Terima pesan dinonaktifkan karena token diubah.")
        }
    }

    fun updateChatId(value: String) {
        val v = value.trim()
        if (v == chatId) return
        chatId = v
        prefs.edit().putString(KEY_CHAT_ID, v).apply()
    }

    // ------------------------------------------------------- Pengaturan API

    var apiUrl by mutableStateOf(
        prefs.getString(KEY_API_URL, null)?.takeIf { it.isNotBlank() }
            ?: MxpApi.DEFAULT_FEEDBACK_URL
    )
        private set
    var apiBrand by mutableStateOf(
        prefs.getString(KEY_API_BRAND, null)?.takeIf { it.isNotBlank() }
            ?: MxpApi.DEFAULT_BRAND
    )
        private set
    var apiVipKey by mutableStateOf(prefs.getString(KEY_API_VIP_KEY, "") ?: "")
        private set
    var apiHwid by mutableStateOf(prefs.getString(KEY_API_HWID, "") ?: "")
        private set

    fun updateApiUrl(value: String) {
        val v = value.trim()
        if (v == apiUrl) return
        apiUrl = v
        prefs.edit().putString(KEY_API_URL, v).apply()
        apiFormError = null
    }

    fun updateApiBrand(value: String) {
        val v = value.trim()
        if (v == apiBrand) return
        apiBrand = v
        prefs.edit().putString(KEY_API_BRAND, v).apply()
    }

    fun updateApiVipKey(value: String) {
        val v = value.trim()
        if (v == apiVipKey) return
        apiVipKey = v
        prefs.edit().putString(KEY_API_VIP_KEY, v).apply()
    }

    fun updateApiHwid(value: String) {
        val v = value.trim()
        if (v == apiHwid) return
        apiHwid = v
        prefs.edit().putString(KEY_API_HWID, v).apply()
    }

    fun testConnection() {
        val t = token.trim()
        if (t.isEmpty()) {
            testState = TestState.Error("Token masih kosong.")
            return
        }
        testState = TestState.Loading
        viewModelScope.launch {
            val api = TelegramApi(t)
            try {
                when (val r = withRateLimit(logRetry = false) { api.getMe() }) {
                    is TgResult.Ok -> {
                        val name = r.value.firstName.orEmpty()
                        val uname = r.value.username?.let { " (@$it)" }.orEmpty()
                        testState = TestState.Success("Bot terhubung: ${name.ifBlank { "Tanpa nama" }}$uname")
                    }
                    is TgResult.Err -> testState = TestState.Error(errorText(r))
                }
            } finally {
                api.close()
            }
        }
    }

    fun detectChatIds() {
        val t = token.trim()
        if (t.isEmpty()) {
            detectInfo = DetectInfo("Token masih kosong.", isError = true)
            addLog(LogLevel.ERROR, "Isi token dulu sebelum mendeteksi Chat ID.")
            return
        }
        if (isDetecting) return
        if (isSyncingChat) {
            detectInfo = DetectInfo("Sinkronisasi chat sedang berjalan, coba lagi sebentar.", isError = true)
            return
        }
        isDetecting = true
        detectInfo = null

        // Kandidat dari riwayat chat lokal (tetap bisa dideteksi walau update Telegram sudah terpakai).
        val localChats = LinkedHashMap<String, String>()
        for (m in chatMessages) {
            val id = m.chatId.trim()
            if (id.isEmpty()) continue
            val sender = m.sender
            val isRealName = sender.isNotBlank() && sender != "Saya" && sender != "Sistem"
            if (!localChats.containsKey(id)) {
                localChats[id] = if (isRealName) sender else "Riwayat chat"
            } else if (localChats[id] == "Riwayat chat" && isRealName) {
                localChats[id] = sender
            }
        }

        val wasPolling = pollingEnabled
        if (wasPolling) pausePolling()

        viewModelScope.launch {
            val api = TelegramApi(t)
            val merged = LinkedHashMap<String, String>()
            var tgError: String? = null
            try {
                when (val r = withRateLimit(logRetry = false) { api.getRecentChats() }) {
                    is TgResult.Ok -> {
                        for ((id, name) in r.value) merged[id] = name
                    }
                    is TgResult.Err -> {
                        tgError = errorText(r)
                    }
                }
            } finally {
                api.close()
                val tgCount = merged.size
                val localOnlyCount = localChats.keys.count { !merged.containsKey(it) }
                for ((id, name) in localChats) {
                    if (!merged.containsKey(id)) merged[id] = name
                }
                detectedChats = merged.map { it.key to it.value }
                if (merged.isEmpty()) {
                    val msg = if (tgError != null) {
                        "Deteksi gagal: $tgError"
                    } else {
                        "Belum ada chat terdeteksi. Kirim pesan ke bot dari Telegram atau kirim pesan dulu, lalu tekan Deteksi lagi."
                    }
                    detectInfo = DetectInfo(msg, isError = true)
                    addLog(if (tgError != null) LogLevel.ERROR else LogLevel.WARN, msg)
                } else {
                    val msg = when {
                        tgError != null ->
                            "Ditemukan ${merged.size} chat dari riwayat lokal (Telegram: $tgError). Pilih \"Pakai\"."
                        tgCount == 0 ->
                            "Ditemukan ${merged.size} chat dari riwayat lokal. Pilih \"Pakai\"."
                        localOnlyCount > 0 ->
                            "Ditemukan ${merged.size} chat ($tgCount dari Telegram, $localOnlyCount dari riwayat lokal). Pilih \"Pakai\"."
                        else ->
                            "Ditemukan ${merged.size} chat dari Telegram. Pilih \"Pakai\"."
                    }
                    detectInfo = DetectInfo(msg, isError = false)
                    addLog(if (tgError != null) LogLevel.WARN else LogLevel.OK, msg)
                }
                isDetecting = false
                if (wasPolling && pollingEnabled) startPolling()
            }
        }
    }

    // ---------------------------------------------------------- Layar Kirim

    var message by mutableStateOf("")
    val images = mutableStateListOf<PickedImage>()
    var countText by mutableStateOf("1")
        private set
    var delayText by mutableStateOf("2")
        private set

    var isSending by mutableStateOf(false)
        private set
    var progressDone by mutableStateOf(0)
        private set
    var progressTotal by mutableStateOf(0)
        private set
    var progressFailed by mutableStateOf(0)
        private set
    var formError by mutableStateOf<String?>(null)
        private set

    val logs = mutableStateListOf<LogEntry>()
    private var logSeq = 0L
    private var sendJob: Job? = null

    fun onCountTextChange(value: String) {
        countText = value.filter { it.isDigit() }.take(3)
    }

    fun onDelayTextChange(value: String) {
        delayText = value
            .replace(',', '.')
            .filter { it.isDigit() || it == '.' }
            .take(6)
    }

    fun addImages(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        var skipped = 0
        for (uri in uris) {
            if (images.size >= MAX_IMAGES) {
                skipped++
                continue
            }
            if (images.any { it.uri == uri }) continue
            val name = ImageUtils.queryName(ctx, uri)
            val mime = ImageUtils.resolveMime(ctx, uri, name)
            images.add(PickedImage(uri, name, mime))
        }
        if (skipped > 0) {
            addLog(LogLevel.WARN, "Maksimal $MAX_IMAGES gambar. $skipped gambar diabaikan.")
        }
    }

    fun removeImage(uri: Uri) {
        images.removeAll { it.uri == uri }
    }

    fun addLog(level: LogLevel, text: String) {
        logs.add(LogEntry(logSeq++, System.currentTimeMillis(), level, text))
        while (logs.size > MAX_LOGS) logs.removeAt(0)
    }

    fun clearLogs() {
        if (!isSending && !isApiSending) logs.clear()
    }

    private fun failForm(msg: String): Boolean {
        formError = msg
        addLog(LogLevel.ERROR, msg)
        return false
    }

    fun startSending() {
        if (isSending) return
        if (isApiSending) {
            failForm("Tunggu pengiriman API selesai.")
            return
        }

        val t = token.trim()
        val chat = chatId.trim()
        if (t.isEmpty() || chat.isEmpty()) {
            failForm("Token dan Chat ID wajib diisi. Buka tab Pengaturan.")
            return
        }

        val text = message.trim()
        val picked = images.toList()
        if (text.isEmpty() && picked.isEmpty()) {
            failForm("Isi pesan atau pilih minimal satu gambar.")
            return
        }

        val count = countText.toIntOrNull()
        if (count == null || count < 1 || count > 999) {
            failForm("Jumlah kirim harus antara 1 dan 999.")
            return
        }

        val delaySec = delayText.toDoubleOrNull()
        if (delaySec == null || delaySec < 1.0) {
            failForm("Jeda minimal 1 detik (batas aman Telegram).")
            return
        }
        if (delaySec > 3600.0) {
            failForm("Jeda maksimal 3600 detik.")
            return
        }

        if (picked.isEmpty() && text.length > 4096) {
            failForm("Pesan teks maksimal 4096 karakter (sekarang ${text.length}).")
            return
        }

        formError = null
        val totalSteps = count * if (picked.isNotEmpty()) picked.size else 1
        isSending = true
        progressDone = 0
        progressFailed = 0
        progressTotal = totalSteps
        addLog(
            LogLevel.INFO,
            buildString {
                append("Mulai: $count putaran, jeda ${Format.seconds(delaySec)} dtk")
                if (picked.isNotEmpty()) {
                    append(", ${picked.size} gambar, caption ${if (text.isEmpty()) "kosong" else "aktif"}")
                }
            }
        )

        sendJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            val api = TelegramApi(t)
            var okCount = 0
            var failCount = 0
            var haltedByError = false

            fun bumpDone() {
                progressDone = okCount + failCount
            }

            try {
                if (picked.isNotEmpty()) {
                    // Siapkan gambar sekali di awal (IO thread) agar tidak diulang tiap putaran.
                    val prepared = ArrayList<PreparedPhoto>()
                    for (img in picked) {
                        val photo = try {
                            withContext(Dispatchers.IO) { ImageUtils.preparePhoto(ctx, img) }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            null
                        }
                        if (photo == null) {
                            failCount++
                            progressFailed = failCount
                            bumpDone()
                            addLog(LogLevel.ERROR, "Gagal memproses gambar \"${img.name}\". Pengiriman dibatalkan.")
                            haltedByError = true
                            break
                        }
                        prepared.add(photo)
                    }

                    if (!haltedByError) {
                        if (text.length > 1024) {
                            addLog(LogLevel.WARN, "Caption gambar dibatasi 1024 karakter oleh Telegram; sisanya tidak ikut terkirim.")
                        }
                        val caption = text.take(1024).ifEmpty { null }

                        outer@ for (round in 1..count) {
                            ensureActive()
                            for (photo in prepared) {
                                ensureActive()
                                when (val res = withRateLimit { api.sendPhoto(chat, photo, caption) }) {
                                    is TgResult.Ok -> {
                                        okCount++
                                        bumpDone()
                                        addLog(LogLevel.OK, "Terkirim (putaran $round/$count): ${photo.fileName}")
                                        val preview = if (caption != null) {
                                            "🖼 ${photo.fileName} — ${caption.take(80)}"
                                        } else {
                                            "🖼 ${photo.fileName}"
                                        }
                                        addChatMessage(
                                            ChatMessage(
                                                id = newId(),
                                                chatId = chat,
                                                outgoing = true,
                                                sender = "Saya",
                                                text = preview,
                                                time = System.currentTimeMillis(),
                                                isImage = true,
                                                messageId = res.value.takeIf { it > 0L }
                                            )
                                        )
                                    }
                                    is TgResult.Err -> {
                                        failCount++
                                        progressFailed = failCount
                                        bumpDone()
                                        addLog(LogLevel.ERROR, "Gagal: ${errorText(res)}")
                                        haltedByError = true
                                        break@outer
                                    }
                                }
                            }
                            if (round < count) delay((delaySec * 1000).toLong())
                        }
                    }
                } else {
                    for (round in 1..count) {
                        ensureActive()
                        when (val res = withRateLimit { api.sendMessage(chat, text) }) {
                            is TgResult.Ok -> {
                                okCount++
                                bumpDone()
                                addLog(LogLevel.OK, "Terkirim (putaran $round/$count)")
                                addChatMessage(
                                    ChatMessage(
                                        id = newId(),
                                        chatId = chat,
                                        outgoing = true,
                                        sender = "Saya",
                                        text = text,
                                        time = System.currentTimeMillis(),
                                        messageId = res.value.takeIf { it > 0L }
                                    )
                                )
                            }
                            is TgResult.Err -> {
                                failCount++
                                progressFailed = failCount
                                bumpDone()
                                addLog(LogLevel.ERROR, "Gagal: ${errorText(res)}")
                                haltedByError = true
                                break
                            }
                        }
                        if (round < count) delay((delaySec * 1000).toLong())
                    }
                }
            } catch (ce: CancellationException) {
                addLog(LogLevel.WARN, "Pengiriman dihentikan oleh pengguna.")
                throw ce
            } catch (e: Exception) {
                addLog(LogLevel.ERROR, "Pengiriman gagal karena error tak terduga: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                api.close()
                isSending = false
                val prefix = if (haltedByError) "Selesai (dihentikan karena error)" else "Selesai"
                addLog(LogLevel.INFO, "$prefix: $okCount berhasil, $failCount gagal.")
            }
        }
    }

    fun stopSending() {
        sendJob?.cancel()
    }

    // ------------------------------------------------------------ Layar API

    var apiCaption by mutableStateOf("")
    val apiImages = mutableStateListOf<PickedImage>()

    var isApiSending by mutableStateOf(false)
        private set
    var apiProgressDone by mutableStateOf(0)
        private set
    var apiProgressTotal by mutableStateOf(0)
        private set
    var apiProgressFailed by mutableStateOf(0)
        private set
    var apiFormError by mutableStateOf<String?>(null)
        private set
    private var apiSendJob: Job? = null

    fun addApiImages(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        var skipped = 0
        for (uri in uris) {
            if (apiImages.size >= MAX_IMAGES) {
                skipped++
                continue
            }
            if (apiImages.any { it.uri == uri }) continue
            val name = ImageUtils.queryName(ctx, uri)
            val mime = ImageUtils.resolveMime(ctx, uri, name)
            apiImages.add(PickedImage(uri, name, mime))
        }
        if (skipped > 0) {
            addLog(LogLevel.WARN, "Maksimal $MAX_IMAGES gambar. $skipped gambar diabaikan.")
        }
    }

    fun removeApiImage(uri: Uri) {
        apiImages.removeAll { it.uri == uri }
    }

    private fun failApiForm(msg: String): Boolean {
        apiFormError = msg
        addLog(LogLevel.ERROR, msg)
        return false
    }

    fun startApiSending() {
        if (isApiSending) return
        if (isSending) {
            failApiForm("Tunggu pengiriman di tab Kirim selesai.")
            return
        }

        val url = apiUrl.trim()
        val parsedUrl = url.toHttpUrlOrNull()
        if (parsedUrl == null || parsedUrl.scheme != "https" || parsedUrl.host.isBlank()) {
            failApiForm("URL API harus HTTPS dan valid. Contoh: ${MxpApi.DEFAULT_FEEDBACK_URL}")
            return
        }

        val brandToken = MxpToken.decode()
        if (brandToken.length < MxpApi.MIN_TOKEN_LENGTH) {
            failApiForm("Token brand tertanam tidak valid (minimal ${MxpApi.MIN_TOKEN_LENGTH} karakter).")
            return
        }

        val caption = apiCaption.trim()
        if (caption.length > API_CAPTION_MAX) {
            failApiForm("Caption maksimal $API_CAPTION_MAX karakter (sekarang ${caption.length}).")
            return
        }

        val picked = apiImages.toList()
        if (picked.isEmpty()) {
            failApiForm("Pilih minimal satu gambar — API mewajibkan gambar JPEG.")
            return
        }

        val count = countText.toIntOrNull()
        if (count == null || count < 1 || count > 999) {
            failApiForm("Jumlah kirim harus antara 1 dan 999.")
            return
        }

        val delaySec = delayText.toDoubleOrNull()
        if (delaySec == null || delaySec < 1.0) {
            failApiForm("Jeda minimal 1 detik (batas aman).")
            return
        }
        if (delaySec > 3600.0) {
            failApiForm("Jeda maksimal 3600 detik.")
            return
        }

        apiFormError = null
        val totalSteps = count * picked.size
        isApiSending = true
        apiProgressDone = 0
        apiProgressFailed = 0
        apiProgressTotal = totalSteps
        addLog(
            LogLevel.INFO,
            "Mulai API (MXP Feedback): $count putaran, jeda ${Format.seconds(delaySec)} dtk, ${picked.size} gambar, caption ${caption.length} karakter"
        )

        apiSendJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            var api: MxpApi? = null
            var okCount = 0
            var failCount = 0
            var haltedByError = false

            fun bumpDone() {
                apiProgressDone = okCount + failCount
            }

            try {
                val client = MxpApi(url, brandToken, apiBrand, apiVipKey, apiHwid)
                api = client
                // Siapkan gambar sekali di awal (IO thread): selalu dikonversi ke JPEG.
                val prepared = ArrayList<Pair<String, ByteArray>>()
                for (img in picked) {
                    val jpeg = try {
                        withContext(Dispatchers.IO) { ImageUtils.prepareJpeg(ctx, img) }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        null
                    }
                    if (jpeg == null) {
                        failCount++
                        apiProgressFailed = failCount
                        bumpDone()
                        addLog(LogLevel.ERROR, "Gagal memproses gambar \"${img.name}\" ke JPEG. Pengiriman dibatalkan.")
                        haltedByError = true
                        break
                    }
                    prepared.add(img.name to jpeg)
                }

                if (!haltedByError) {
                    outer@ for (round in 1..count) {
                        ensureActive()
                        for ((name, jpeg) in prepared) {
                            ensureActive()
                            when (val res = withRateLimit(service = "API") { client.sendFeedback(jpeg, caption) }) {
                                is TgResult.Ok -> {
                                    okCount++
                                    bumpDone()
                                    val serverMsg = res.value.take(80)
                                    val suffix = if (serverMsg.isNotBlank() && !serverMsg.equals("ok", ignoreCase = true)) {
                                        " — $serverMsg"
                                    } else {
                                        ""
                                    }
                                    addLog(
                                        LogLevel.OK,
                                        "Terkirim via API (putaran $round/$count): $name$suffix"
                                    )
                                }
                                is TgResult.Err -> {
                                    failCount++
                                    apiProgressFailed = failCount
                                    bumpDone()
                                    addLog(LogLevel.ERROR, "Gagal (API): ${apiErrorText(res)}")
                                    haltedByError = true
                                    break@outer
                                }
                            }
                        }
                        if (round < count) delay((delaySec * 1000).toLong())
                    }
                }
            } catch (ce: CancellationException) {
                addLog(LogLevel.WARN, "Pengiriman API dihentikan oleh pengguna.")
                throw ce
            } catch (e: Exception) {
                addLog(LogLevel.ERROR, "Pengiriman API gagal karena error tak terduga: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                api?.close()
                isApiSending = false
                val prefix = if (haltedByError) "Selesai API (dihentikan karena error)" else "Selesai API"
                addLog(LogLevel.INFO, "$prefix: $okCount berhasil, $failCount gagal.")
            }
        }
    }

    fun stopApiSending() {
        apiSendJob?.cancel()
    }

    private fun apiErrorText(e: TgResult.Err): String {
        val d = e.description
        val lower = d.lowercase(Locale.ROOT)
        fun has(s: String) = lower.contains(s)
        return when {
            e.code == 429 -> "Kena rate limit API (429). Coba lagi dalam ${e.retryAfter ?: 5} detik."
            e.code == -1 -> d
            has("invalid upload key") ->
                "Token brand ditolak server (Invalid upload key). Pastikan endpoint memakai token brand yang benar."
            has("worker configuration incomplete") ->
                "Konfigurasi worker di server belum lengkap (Worker configuration incomplete)."
            has("jpeg required") -> "Server mewajibkan gambar JPEG (JPEG required)."
            has("image too large") -> "Gambar terlalu besar untuk server (Image too large). Coba gambar lain."
            has("chat not found") -> "Chat tujuan tidak ditemukan (chat not found)."
            has("bot is not a member") -> "Bot belum menjadi anggota chat tujuan (bot is not a member)."
            has("not enough rights") -> "Bot tidak punya izin yang cukup (not enough rights)."
            has("message thread not found") -> "Thread pesan tidak ditemukan (message thread not found)."
            has("unauthorized") -> "API menolak: Unauthorized. Periksa token brand / endpoint."
            has("forbidden") -> "API menolak: Forbidden."
            e.code == 200 || e.code == 400 -> d
            else -> "$d (kode ${e.code})"
        }
    }

    // ------------------------------------------------------------- Layar Chat

    val chatMessages = mutableStateListOf<ChatMessage>()
    var chatInput by mutableStateOf("")
    var chatAttachment by mutableStateOf<ChatAttachment?>(null)
        private set
    var isChatSending by mutableStateOf(false)
        private set
    var chatMediaError by mutableStateOf<String?>(null)
        private set

    var pollingEnabled by mutableStateOf(false)
        private set
    var pollingError by mutableStateOf<String?>(null)
        private set
    var isSyncingChat by mutableStateOf(false)
        private set
    var chatSyncInfo by mutableStateOf<String?>(null)
        private set
    private var pollJob: Job? = null
    private var pollGeneration = 0

    init {
        loadChatHistory()
    }

    fun togglePolling(enabled: Boolean) {
        if (enabled) startPolling() else stopPolling()
    }

    fun startPolling() {
        if (pollJob?.isActive == true) return
        if (isSyncingChat) {
            pollingError = "Sinkronisasi sedang berjalan, coba lagi sebentar."
            return
        }
        val t = token.trim()
        if (t.isEmpty()) {
            pollingError = "Token belum diisi. Buka tab Pengaturan."
            pollingEnabled = false
            return
        }
        pollingEnabled = true
        pollingError = null
        val generation = ++pollGeneration

        pollJob = viewModelScope.launch {
            val api = TelegramApi(t)
            var offset = prefs.getLong(KEY_UPDATE_OFFSET, 0L)
            var lastLoggedError: String? = null
            try {
                while (isActive) {
                    when (val res = api.getUpdates(offset, timeoutSec = 20)) {
                        is TgResult.Ok -> {
                            pollingError = null
                            lastLoggedError = null
                            if (res.value.isNotEmpty()) {
                                val incoming = ArrayList<ChatMessage>(res.value.size)
                                for (u in res.value) {
                                    offset = maxOf(offset, u.updateId + 1)
                                    incoming.add(
                                        ChatMessage(
                                            id = newId(),
                                            chatId = u.chatId,
                                            outgoing = false,
                                            sender = u.sender,
                                            text = u.text,
                                            time = u.dateMillis,
                                            messageId = u.messageId.takeIf { it > 0L }
                                        )
                                    )
                                }
                                addChatMessages(incoming)
                                prefs.edit().putLong(KEY_UPDATE_OFFSET, offset).apply()
                            }
                        }
                        is TgResult.Err -> {
                            val msg = errorText(res)
                            pollingError = msg
                            // Error fatal: token salah / webhook aktif.
                            if (res.code == 401 || res.code == 404 || res.code == 409) {
                                addLog(LogLevel.ERROR, "Terima pesan gagal: $msg")
                                if (pollGeneration == generation) pollingEnabled = false
                                break
                            }
                            if (msg != lastLoggedError) {
                                addLog(LogLevel.WARN, "Terima pesan: $msg")
                                lastLoggedError = msg
                            }
                            val waitMs = if (res.code == 429) {
                                (res.retryAfter ?: 5).coerceIn(1, 120) * 1000L
                            } else {
                                3000L
                            }
                            delay(waitMs)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                api.close()
            }
        }
    }

    /** Hentikan sementara (mis. saat aplikasi ke background) tanpa mematikan sakelar. */
    fun pausePolling() {
        pollJob?.cancel()
        pollJob = null
    }

    fun stopPolling() {
        pollingEnabled = false
        pausePolling()
    }

    fun attachChatMedia(uri: Uri) {
        if (isChatSending) return
        val ctx = getApplication<Application>()
        val name = ImageUtils.queryName(ctx, uri)
        val mime = ImageUtils.resolveMime(ctx, uri, name)
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val isVideo = mime.startsWith("video/") || ext in VIDEO_EXTENSIONS
        if (isVideo) {
            val size = ImageUtils.querySize(ctx, uri)
            if (size != null && size > ImageUtils.MAX_VIDEO_BYTES) {
                val mb = size / (1024L * 1024L)
                val msg = "Video terlalu besar ($mb MB). Batas Telegram 50 MB."
                chatMediaError = msg
                addLog(LogLevel.WARN, msg)
                return
            }
        }
        chatMediaError = null
        chatAttachment = ChatAttachment(uri, name, mime, isVideo)
    }

    fun clearChatAttachment() {
        chatAttachment = null
        chatMediaError = null
    }

    /**
     * Ambil pesan masuk yang masih tersimpan di antrean update Telegram (getUpdates)
     * lalu gabungkan ke riwayat lokal. Bot API tidak menyediakan riwayat chat penuh:
     * hanya update yang belum terkonfirmasi (umumnya pesan masuk < 24 jam) yang bisa diambil.
     * [auto] = dipanggil otomatis saat tab Chat dibuka (dilewati bila polling aktif).
     */
    fun syncChatFromTelegram(auto: Boolean = false) {
        if (isSyncingChat || isDetecting) return
        val t = token.trim()
        if (t.isEmpty()) {
            if (auto) return
            chatSyncInfo = "Token belum diisi. Buka tab Pengaturan."
            addLog(LogLevel.ERROR, "Sinkronisasi chat: token belum diisi.")
            return
        }
        if (auto && pollingEnabled) return
        isSyncingChat = true
        chatSyncInfo = null

        val wasPolling = pollingEnabled
        if (wasPolling) pausePolling()

        viewModelScope.launch {
            val api = TelegramApi(t)
            var added = 0
            var skipped = 0
            var rounds = 0
            var offset = prefs.getLong(KEY_UPDATE_OFFSET, 0L)
            var errorMsg: String? = null
            try {
                while (rounds < 20) {
                    rounds++
                    when (val res = withRateLimit(logRetry = false) { api.getUpdates(offset, timeoutSec = 0) }) {
                        is TgResult.Ok -> {
                            val updates = res.value
                            if (updates.isEmpty()) break
                            val fresh = ArrayList<ChatMessage>()
                            for (u in updates) {
                                offset = maxOf(offset, u.updateId + 1)
                                val mid = u.messageId.takeIf { it > 0L }
                                val duplicate = mid != null && (
                                    chatMessages.any { it.chatId == u.chatId && it.messageId == mid } ||
                                        fresh.any { it.chatId == u.chatId && it.messageId == mid }
                                    )
                                if (duplicate) {
                                    skipped++
                                    continue
                                }
                                fresh.add(
                                    ChatMessage(
                                        id = newId(),
                                        chatId = u.chatId,
                                        outgoing = false,
                                        sender = u.sender,
                                        text = u.text,
                                        time = u.dateMillis,
                                        messageId = mid
                                    )
                                )
                            }
                            prefs.edit().putLong(KEY_UPDATE_OFFSET, offset).apply()
                            if (fresh.isNotEmpty()) {
                                addChatMessages(fresh)
                                added += fresh.size
                            }
                        }
                        is TgResult.Err -> {
                            errorMsg = errorText(res)
                            break
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                errorMsg = e.message ?: e.javaClass.simpleName
            } finally {
                api.close()
                isSyncingChat = false
                if (wasPolling && pollingEnabled) startPolling()
            }
            if (errorMsg != null) {
                chatSyncInfo = "Sinkron gagal: $errorMsg"
                addLog(LogLevel.ERROR, "Sinkronisasi chat gagal: $errorMsg")
            } else {
                chatSyncInfo = when {
                    added > 0 && skipped > 0 -> "Sinkron: $added pesan baru, $skipped duplikat dilewati."
                    added > 0 -> "Sinkron: $added pesan masuk baru ditambahkan."
                    skipped > 0 -> "Sinkron: $skipped pesan sudah ada di riwayat."
                    else -> "Tidak ada pesan masuk baru di Telegram (Bot API hanya bisa mengambil update yang belum terkonfirmasi)."
                }
                addLog(LogLevel.OK, "Sinkronisasi chat: $added baru, $skipped duplikat.")
            }
        }
    }

    fun sendChatMessage() {
        if (isChatSending) return
        val text = chatInput.trim()
        val attachment = chatAttachment
        if (text.isEmpty() && attachment == null) return
        val t = token.trim()
        val chat = chatId.trim()
        if (t.isEmpty() || chat.isEmpty()) {
            addLog(LogLevel.ERROR, "Isi Token dan Chat ID di tab Pengaturan dulu.")
            return
        }
        if (attachment == null && text.length > 4096) {
            chatMediaError = "Pesan maksimal 4096 karakter."
            addLog(LogLevel.ERROR, chatMediaError!!)
            return
        }
        if (attachment != null && text.length > 1024) {
            chatMediaError = "Caption foto/video maksimal 1024 karakter."
            addLog(LogLevel.ERROR, chatMediaError!!)
            return
        }
        chatMediaError = null
        val originalInput = chatInput
        chatInput = ""
        chatAttachment = null
        isChatSending = true

        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val api = TelegramApi(t)
            var tempFile: File? = null

            fun restoreOnFailure() {
                if (chatInput.isBlank()) chatInput = originalInput
                if (chatAttachment == null) attachment?.let { chatAttachment = it }
            }

            fun addSystemError(msg: String) {
                addChatMessage(
                    ChatMessage(
                        id = newId(),
                        chatId = chat,
                        outgoing = false,
                        sender = "Sistem",
                        text = "⚠️ Gagal mengirim: $msg",
                        time = System.currentTimeMillis()
                    )
                )
            }

            try {
                if (attachment == null) {
                    when (val res = withRateLimit { api.sendMessage(chat, text) }) {
                        is TgResult.Ok -> {
                            addChatMessage(
                                ChatMessage(
                                    id = newId(),
                                    chatId = chat,
                                    outgoing = true,
                                    sender = "Saya",
                                    text = text,
                                    time = System.currentTimeMillis(),
                                    messageId = res.value.takeIf { it > 0L }
                                )
                            )
                        }
                        is TgResult.Err -> {
                            val msg = errorText(res)
                            addLog(LogLevel.ERROR, "Gagal kirim pesan: $msg")
                            addSystemError(msg)
                            restoreOnFailure()
                        }
                    }
                } else if (attachment.isVideo) {
                    val video = try {
                        withContext(Dispatchers.IO) { ImageUtils.prepareVideo(ctx, attachment) }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        val msg = e.message ?: "Video tidak bisa diproses."
                        addLog(LogLevel.ERROR, "Gagal memproses video: $msg")
                        addSystemError(msg)
                        restoreOnFailure()
                        null
                    }
                    if (video != null) {
                        tempFile = video.file
                        val caption = text.ifEmpty { null }
                        when (val res = withRateLimit { api.sendVideo(chat, video, caption) }) {
                            is TgResult.Ok -> {
                                addLog(LogLevel.OK, "Video terkirim: ${video.fileName}")
                                addChatMessage(
                                    ChatMessage(
                                        id = newId(),
                                        chatId = chat,
                                        outgoing = true,
                                        sender = "Saya",
                                        text = buildMediaPreview("🎬", video.fileName, caption),
                                        time = System.currentTimeMillis(),
                                        isImage = true,
                                        messageId = res.value.takeIf { it > 0L }
                                    )
                                )
                            }
                            is TgResult.Err -> {
                                val msg = errorText(res)
                                addLog(LogLevel.ERROR, "Gagal kirim video: $msg")
                                addSystemError(msg)
                                restoreOnFailure()
                            }
                        }
                    }
                } else {
                    val photo = try {
                        withContext(Dispatchers.IO) {
                            ImageUtils.preparePhoto(
                                ctx,
                                PickedImage(attachment.uri, attachment.name, attachment.mime)
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        val msg = e.message ?: "Gambar tidak bisa diproses."
                        addLog(LogLevel.ERROR, "Gagal memproses gambar: $msg")
                        addSystemError(msg)
                        restoreOnFailure()
                        null
                    }
                    if (photo != null) {
                        val caption = text.ifEmpty { null }
                        when (val res = withRateLimit { api.sendPhoto(chat, photo, caption) }) {
                            is TgResult.Ok -> {
                                addLog(LogLevel.OK, "Foto terkirim: ${photo.fileName}")
                                addChatMessage(
                                    ChatMessage(
                                        id = newId(),
                                        chatId = chat,
                                        outgoing = true,
                                        sender = "Saya",
                                        text = buildMediaPreview("🖼", photo.fileName, caption),
                                        time = System.currentTimeMillis(),
                                        isImage = true,
                                        messageId = res.value.takeIf { it > 0L }
                                    )
                                )
                            }
                            is TgResult.Err -> {
                                val msg = errorText(res)
                                addLog(LogLevel.ERROR, "Gagal kirim foto: $msg")
                                addSystemError(msg)
                                restoreOnFailure()
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                addLog(LogLevel.ERROR, "Gagal mengirim ke chat: $msg")
                addSystemError(msg)
                restoreOnFailure()
            } finally {
                tempFile?.delete()
                api.close()
                isChatSending = false
            }
        }
    }

    private fun buildMediaPreview(icon: String, fileName: String, caption: String?): String =
        if (caption.isNullOrBlank()) "$icon $fileName" else "$icon $fileName — ${caption.take(80)}"

    /** Hapus satu pesan dari riwayat lokal; opsional hapus juga pesannya di Telegram. */
    fun deleteChatMessage(id: String, deleteOnTelegram: Boolean = false) {
        val idx = chatMessages.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = chatMessages.removeAt(idx)
        saveChatHistory()
        if (deleteOnTelegram) deleteMessagesOnTelegram(listOf(removed))
    }

    /**
     * Hapus seluruh riwayat chat di perangkat. Bila [deleteOnTelegram] true, coba
     * hapus juga pesan yang punya ID Telegram (Bot API membatasi umur < 48 jam).
     */
    fun clearChatHistory(deleteOnTelegram: Boolean = false) {
        val snapshot = chatMessages.toList()
        chatMessages.clear()
        prefs.edit().remove(KEY_CHAT_HISTORY).apply()
        addLog(LogLevel.INFO, "Riwayat chat dihapus.")
        if (deleteOnTelegram) deleteMessagesOnTelegram(snapshot)
    }

    private fun deleteMessagesOnTelegram(messages: List<ChatMessage>) {
        val targets = messages.filter { (it.messageId ?: 0L) > 0L }
        if (targets.isEmpty()) {
            addLog(LogLevel.WARN, "Tidak ada pesan dengan ID Telegram yang bisa dihapus di Telegram.")
            return
        }
        val t = token.trim()
        if (t.isEmpty()) {
            addLog(LogLevel.ERROR, "Token belum diisi; penghapusan di Telegram dilewati.")
            return
        }
        viewModelScope.launch {
            val api = TelegramApi(t)
            var ok = 0
            var fail = 0
            var logged = 0
            try {
                for (m in targets) {
                    val mid = m.messageId ?: continue
                    when (val res = withRateLimit { api.deleteMessage(m.chatId, mid) }) {
                        is TgResult.Ok -> ok++
                        is TgResult.Err -> {
                            fail++
                            if (logged < 5) {
                                addLog(LogLevel.WARN, "Gagal hapus pesan Telegram #$mid: ${errorText(res)}")
                                logged++
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                addLog(LogLevel.ERROR, "Hapus pesan Telegram gagal: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                api.close()
            }
            if (ok > 0 || fail > 0) {
                val extra = if (fail > 0) " (pesan > 48 jam atau tanpa izin tidak bisa dihapus bot)" else ""
                addLog(
                    if (fail == 0) LogLevel.OK else LogLevel.WARN,
                    "Hapus di Telegram selesai: $ok berhasil, $fail gagal$extra."
                )
            }
        }
    }

    // ------------------------------------------------------------- Internal

    private suspend fun <T> withRateLimit(
        logRetry: Boolean = true,
        service: String = "Telegram",
        block: suspend () -> TgResult<T>
    ): TgResult<T> {
        var attempts = 0
        while (true) {
            val res = block()
            if (res is TgResult.Err && res.code == 429 && attempts < 6) {
                val wait = (res.retryAfter ?: 5).coerceIn(1, 300)
                if (logRetry) {
                    addLog(LogLevel.WARN, "Kena limit $service (429). Menunggu $wait detik...")
                }
                delay(wait * 1000L + 300L)
                attempts++
                continue
            }
            return res
        }
    }

    private fun errorText(e: TgResult.Err): String {
        val d = e.description
        return when {
            e.code == 401 -> "Token tidak valid (401 Unauthorized)."
            e.code == 404 -> "Token tidak valid (404 Not Found)."
            e.code == 409 -> "Konflik: webhook bot sedang aktif. Nonaktifkan webhook agar getUpdates bisa dipakai."
            e.code == 429 -> "Kena rate limit Telegram. Coba lagi dalam ${e.retryAfter ?: 5} detik."
            d.contains("chat not found", ignoreCase = true) ->
                "Chat ID tidak ditemukan. Pastikan ID benar dan bot sudah di-start / berada di chat tersebut."
            d.contains("bot was blocked", ignoreCase = true) -> "Bot diblokir oleh pengguna tersebut."
            d.contains("not enough rights", ignoreCase = true) ->
                "Bot tidak punya izin yang cukup di chat tersebut."
            d.contains("CHAT_WRITE_FORBIDDEN", ignoreCase = true) ->
                "Bot tidak diizinkan mengirim pesan di chat tersebut."
            d.contains("message is too long", ignoreCase = true) -> "Pesan terlalu panjang."
            d.contains("file is too big", ignoreCase = true) ||
                d.contains("request entity too large", ignoreCase = true) ||
                d.contains("video is too large", ignoreCase = true) ||
                d.contains("photo is too large", ignoreCase = true) ->
                "File terlalu besar untuk diunggah ke Telegram (foto maks 10 MB, video maks 50 MB)."
            d.contains("wrong file identifier", ignoreCase = true) ||
                d.contains("IMAGE_PROCESS_FAILED", ignoreCase = true) ->
                "Telegram menolak file gambar tersebut. Coba gambar lain (JPG/PNG)."
            e.code == -1 -> d
            else -> "$d (kode ${e.code})"
        }
    }

    private fun addChatMessage(message: ChatMessage) {
        addChatMessages(listOf(message))
    }

    private fun addChatMessages(newMessages: List<ChatMessage>) {
        if (newMessages.isEmpty()) return
        val fresh = ArrayList<ChatMessage>(newMessages.size)
        for (m in newMessages) {
            val mid = m.messageId
            if (mid != null && mid > 0L) {
                if (chatMessages.any { it.chatId == m.chatId && it.messageId == mid }) continue
                if (fresh.any { it.chatId == m.chatId && it.messageId == mid }) continue
            }
            fresh.add(m)
        }
        if (fresh.isEmpty()) return
        chatMessages.addAll(fresh)
        while (chatMessages.size > MAX_HISTORY) chatMessages.removeAt(0)
        saveChatHistory()
    }

    private fun saveChatHistory() {
        try {
            val arr = JSONArray()
            for (m in chatMessages) {
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("chatId", m.chatId)
                        .put("outgoing", m.outgoing)
                        .put("sender", m.sender)
                        .put("text", m.text)
                        .put("time", m.time)
                        .put("isImage", m.isImage)
                        .put("messageId", m.messageId ?: -1L)
                )
            }
            prefs.edit().putString(KEY_CHAT_HISTORY, arr.toString()).apply()
        } catch (_: Exception) {
            // gagal menyimpan riwayat tidak boleh menghentikan aplikasi
        }
    }

    private fun loadChatHistory() {
        try {
            val raw = prefs.getString(KEY_CHAT_HISTORY, null) ?: return
            val arr = JSONArray(raw)
            val list = ArrayList<ChatMessage>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    ChatMessage(
                        id = o.optString("id"),
                        chatId = o.optString("chatId"),
                        outgoing = o.optBoolean("outgoing"),
                        sender = o.optString("sender"),
                        text = o.optString("text"),
                        time = o.optLong("time"),
                        isImage = o.optBoolean("isImage"),
                        messageId = o.optLong("messageId", -1L).takeIf { it > 0L }
                    )
                )
            }
            chatMessages.addAll(list.takeLast(MAX_HISTORY))
        } catch (_: Exception) {
            // riwayat rusak -> mulai bersih
        }
    }

    private fun newId(): String = UUID.randomUUID().toString()

    override fun onCleared() {
        stopSending()
        stopApiSending()
        pausePolling()
        super.onCleared()
    }

    companion object {
        const val MAX_IMAGES = 10
        const val API_CAPTION_MAX = 1024
        private const val MAX_HISTORY = 200
        private const val MAX_LOGS = 250
        private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm", "mkv", "3gp", "3g2")

        private const val KEY_TOKEN = "token"
        private const val KEY_CHAT_ID = "chat_id"
        private const val KEY_CHAT_HISTORY = "chat_history"
        private const val KEY_UPDATE_OFFSET = "update_offset"
        private const val KEY_API_URL = "api_url"
        private const val KEY_API_BRAND = "api_brand"
        private const val KEY_API_VIP_KEY = "api_vip_key"
        private const val KEY_API_HWID = "api_hwid"
    }
}
