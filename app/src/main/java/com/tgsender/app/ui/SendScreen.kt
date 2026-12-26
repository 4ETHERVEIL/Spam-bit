package com.tgsender.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tgsender.app.Format
import com.tgsender.app.LogEntry
import com.tgsender.app.LogLevel
import com.tgsender.app.MainViewModel

@Composable
fun SendScreen(vm: MainViewModel, onOpenSettings: () -> Unit) {
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MainViewModel.MAX_IMAGES)
    ) { uris ->
        if (uris.isNotEmpty()) vm.addImages(uris)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ConfigCard(vm = vm, onOpenSettings = onOpenSettings) }
            item { WarningCard() }
            item { MessageCard(vm = vm) }
            item {
                ImagesCard(vm = vm) {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            }
            item { BatchCard(vm = vm) }
            item { LogCard(vm = vm) }
        }
        SendBar(vm = vm)
    }
}

private fun maskToken(token: String): String {
    val t = token.trim()
    return if (t.length <= 8) "••••" else "••••${t.takeLast(4)}"
}

@Composable
private fun ConfigCard(vm: MainViewModel, onOpenSettings: () -> Unit) {
    val configured = vm.token.isNotBlank() && vm.chatId.isNotBlank()
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (configured) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (configured) "Bot siap dipakai" else "Bot belum diatur",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (configured) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (configured) {
                        "Chat ID: ${vm.chatId} • Token: ${maskToken(vm.token)}"
                    } else {
                        "Isi Bot Token dan Chat ID dulu di tab Pengaturan."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (configured) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
            }
            TextButton(onClick = onOpenSettings) {
                Text(if (configured) "Ubah" else "Atur")
            }
        }
    }
}

@Composable
private fun WarningCard() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Gunakan hanya di chat milikmu atau penerima yang memberi izin. Spam melanggar ketentuan Telegram dan bisa membuat bot dibatasi/diblokir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun MessageCard(vm: MainViewModel) {
    val hasImages = vm.images.isNotEmpty()
    OutlinedTextField(
        value = vm.message,
        onValueChange = { if (it.length <= 5000) vm.message = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(if (hasImages) "Pesan / caption gambar" else "Pesan") },
        placeholder = {
            Text(if (hasImages) "Opsional — caption untuk gambar..." else "Tulis pesan yang akan dikirim...")
        },
        minLines = 3,
        maxLines = 7,
        isError = !hasImages && vm.message.trim().length > 4096,
        supportingText = {
            Text(
                if (hasImages) {
                    "${vm.message.length}/1024 karakter caption (caption gambar maks 1024)"
                } else {
                    "${vm.message.length}/4096 karakter"
                }
            )
        }
    )
}

@Composable
private fun ImagesCard(vm: MainViewModel, onPick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gambar",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (vm.images.isEmpty()) {
                            "Belum ada gambar — hanya teks yang dikirim."
                        } else {
                            "${vm.images.size}/${MainViewModel.MAX_IMAGES} gambar dipilih — dikirim berurutan dengan caption."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onPick,
                    enabled = vm.images.size < MainViewModel.MAX_IMAGES
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih")
                }
            }

            if (vm.images.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = vm.images, key = { it.uri.toString() }) { img ->
                        Box {
                            AsyncImage(
                                model = img.uri,
                                contentDescription = img.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.62f))
                                    .clickable { vm.removeImage(img.uri) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hapus ${img.name}",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchCard(vm: MainViewModel) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = "Pengiriman berulang (spam)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.countText,
                    onValueChange = vm::onCountTextChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Jumlah kirim") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("1–999 putaran") }
                )
                OutlinedTextField(
                    value = vm.delayText,
                    onValueChange = vm::onDelayTextChange,
                    modifier = Modifier.weight(1f),
                    label = { Text("Jeda (detik)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    supportingText = { Text("Minimal 1 detik") }
                )
            }
            Text(
                text = "Jeda berlaku antar-putaran. Bila Telegram membalas 429 (terlalu cepat), aplikasi otomatis menunggu sesuai permintaan Telegram.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun LogCard(vm: MainViewModel) {
    val listState = rememberLazyListState()
    val lastLogId = vm.logs.lastOrNull()?.id ?: -1L
    LaunchedEffect(lastLogId) {
        if (vm.logs.isNotEmpty()) {
            listState.animateScrollToItem(vm.logs.lastIndex)
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Log",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = vm::clearLogs,
                    enabled = !vm.isSending && !vm.isApiSending && vm.logs.isNotEmpty()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Bersihkan")
                }
            }
            if (vm.logs.isEmpty()) {
                Text(
                    text = "Belum ada aktivitas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(items = vm.logs, key = { it.id }) { entry ->
                        LogRow(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntry) {
    val color = when (entry.level) {
        LogLevel.OK -> MaterialTheme.colorScheme.primary
        LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
        LogLevel.ERROR -> MaterialTheme.colorScheme.error
        LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = Format.logTime(entry.time),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp, top = 1.dp)
        )
        Text(
            text = entry.text,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SendBar(vm: MainViewModel) {
    val hasImages = vm.images.isNotEmpty()
    val count = vm.countText.toIntOrNull() ?: 0
    val summary = when {
        count <= 0 -> "Lengkapi jumlah kirim terlebih dahulu."
        hasImages -> "$count putaran × ${vm.images.size} gambar = ${count * vm.images.size} kirim"
        else -> "$count pesan teks akan dikirim"
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (vm.isSending) {
                LinearProgressIndicator(
                    progress = {
                        if (vm.progressTotal > 0) {
                            vm.progressDone.toFloat() / vm.progressTotal
                        } else {
                            0f
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Diproses ${vm.progressDone}/${vm.progressTotal} • Berhasil ${vm.progressDone - vm.progressFailed} • Gagal ${vm.progressFailed}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                vm.formError?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (vm.isSending) {
                Button(
                    onClick = vm::stopSending,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Stop Pengiriman", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = vm::startSending,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Kirim Sekarang", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
