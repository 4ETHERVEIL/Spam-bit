package com.tgsender.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tgsender.app.ChatMessage
import com.tgsender.app.Format
import com.tgsender.app.MainViewModel

@Composable
fun ChatScreen(vm: MainViewModel) {
    val listState = rememberLazyListState()
    val lastMessageId = vm.chatMessages.lastOrNull()?.id
    LaunchedEffect(lastMessageId) {
        if (vm.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(vm.chatMessages.lastIndex)
        }
    }
    // Saat tab Chat dibuka, coba ambil pesan masuk yang masih tersimpan di Telegram.
    LaunchedEffect(Unit) {
        vm.syncChatFromTelegram(auto = true)
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.attachChatMedia(uri)
    }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var clearOnTelegram by rememberSaveable { mutableStateOf(false) }
    var deleteTargetId by rememberSaveable { mutableStateOf("") }
    var deleteTargetOnTelegram by rememberSaveable { mutableStateOf(false) }
    val deletableCount = vm.chatMessages.count { (it.messageId ?: 0L) > 0L }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Hapus semua chat?") },
            text = {
                Column {
                    Text(
                        "Riwayat ${vm.chatMessages.size} pesan di perangkat ini akan dihapus."
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = deletableCount > 0) {
                                clearOnTelegram = !clearOnTelegram
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = clearOnTelegram && deletableCount > 0,
                            onCheckedChange = { clearOnTelegram = it },
                            enabled = deletableCount > 0
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (deletableCount > 0) {
                                "Hapus juga di Telegram ($deletableCount pesan, hanya yang < 48 jam)"
                            } else {
                                "Hapus juga di Telegram (tidak ada pesan dengan ID Telegram)"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearChatHistory(deleteOnTelegram = clearOnTelegram && deletableCount > 0)
                        showClearDialog = false
                    }
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    val deleteTarget = if (deleteTargetId.isEmpty()) null else vm.chatMessages.firstOrNull { it.id == deleteTargetId }
    if (deleteTarget != null) {
        val canDeleteOnTelegram = (deleteTarget.messageId ?: 0L) > 0L
        AlertDialog(
            onDismissRequest = {
                deleteTargetId = ""
                deleteTargetOnTelegram = false
            },
            title = { Text("Hapus pesan ini?") },
            text = {
                Column {
                    Text(
                        text = deleteTarget.text.take(160),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Pesan akan dihapus dari riwayat di perangkat ini.")
                    if (canDeleteOnTelegram) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { deleteTargetOnTelegram = !deleteTargetOnTelegram },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = deleteTargetOnTelegram,
                                onCheckedChange = { deleteTargetOnTelegram = it }
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Hapus juga di Telegram (maks 48 jam terakhir)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteChatMessage(
                            id = deleteTarget.id,
                            deleteOnTelegram = deleteTargetOnTelegram && canDeleteOnTelegram
                        )
                        deleteTargetId = ""
                        deleteTargetOnTelegram = false
                    }
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        deleteTargetId = ""
                        deleteTargetOnTelegram = false
                    }
                ) {
                    Text("Batal")
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Status penerimaan pesan (getUpdates)
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (vm.pollingEnabled) "Terima pesan aktif" else "Terima pesan nonaktif",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        val error = vm.pollingError
                        Text(
                            text = error ?: if (vm.chatId.isBlank()) {
                                "Chat ID belum diatur di tab Pengaturan."
                            } else {
                                "Tujuan: ${vm.chatId} • ${vm.chatMessages.size} pesan"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (error != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = vm.pollingEnabled,
                        onCheckedChange = vm::togglePolling
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { vm.syncChatFromTelegram() },
                        enabled = !vm.isSyncingChat,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        if (vm.isSyncingChat) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(if (vm.isSyncingChat) "Menyinkronkan..." else "Sinkronkan")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            clearOnTelegram = false
                            showClearDialog = true
                        },
                        enabled = vm.chatMessages.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus chat")
                    }
                }
                vm.chatSyncInfo?.let { info ->
                    Text(
                        text = info,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (info.startsWith("Sinkron gagal")) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                    )
                }
                if (vm.chatMessages.isNotEmpty()) {
                    Text(
                        text = "Tekan lama pesan untuk menghapus satu pesan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
                    )
                }
            }
        }
        HorizontalDivider()

        if (vm.chatMessages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Belum ada pesan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Pesan masuk dari Telegram diambil otomatis saat tab ini dibuka (lewat getUpdates) atau tekan \"Sinkronkan\". Aktifkan \"Terima pesan\" agar pesan baru terus dipantau, lalu kirim pesan/foto/video lewat kolom di bawah. Pesan dari tab Kirim juga muncul di sini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items = vm.chatMessages, key = { it.id }) { message ->
                    ChatBubble(
                        message = message,
                        onLongClick = {
                            deleteTargetOnTelegram = false
                            deleteTargetId = message.id
                        }
                    )
                }
            }
        }

        // Kolom kirim pesan / foto / video
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                vm.chatMediaError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
                vm.chatAttachment?.let { attachment ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (attachment.isVideo) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = "Video",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                AsyncImage(
                                    model = attachment.uri,
                                    contentDescription = attachment.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (attachment.isVideo) "Video" else "Foto",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = attachment.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (attachment.isVideo) {
                                        "Video • caption maks 1024 karakter"
                                    } else {
                                        "Foto • caption maks 1024 karakter"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = vm::clearChatAttachment,
                                enabled = !vm.isChatSending
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hapus lampiran"
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    FilledIconButton(
                        onClick = { mediaPicker.launch(arrayOf("image/*", "video/*")) },
                        enabled = !vm.isChatSending,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "Lampirkan foto atau video"
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        value = vm.chatInput,
                        onValueChange = {
                            vm.chatInput = if (vm.chatAttachment != null) it.take(1024) else it.take(4096)
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                if (vm.chatAttachment != null) {
                                    "Tulis caption (opsional)..."
                                } else {
                                    "Tulis pesan..."
                                }
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = vm::sendChatMessage,
                        enabled = (vm.chatInput.isNotBlank() || vm.chatAttachment != null) && !vm.isChatSending,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (vm.isChatSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = LocalContentColor.current
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Send,
                                contentDescription = "Kirim pesan"
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(message: ChatMessage, onLongClick: () -> Unit) {
    val isSystem = message.sender == "Sistem"
    val bubbleColor = when {
        isSystem -> MaterialTheme.colorScheme.errorContainer
        message.outgoing -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        isSystem -> MaterialTheme.colorScheme.onErrorContainer
        message.outgoing -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val metaColor = when {
        isSystem -> MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.75f)
        message.outgoing -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = if (message.outgoing) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 4.dp, bottomStart = 16.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (message.outgoing) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = shape,
            color = bubbleColor,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = onLongClick
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!message.outgoing) {
                    Text(
                        text = message.sender,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSystem) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = Format.clock(message.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = metaColor,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
