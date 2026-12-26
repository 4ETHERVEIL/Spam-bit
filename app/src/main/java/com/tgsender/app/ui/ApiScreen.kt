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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Info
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tgsender.app.MainViewModel
import com.tgsender.app.MxpApi

@Composable
fun ApiScreen(vm: MainViewModel, onOpenSettings: () -> Unit) {
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MainViewModel.MAX_IMAGES)
    ) { uris ->
        if (uris.isNotEmpty()) vm.addApiImages(uris)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ApiConfigCard(vm = vm, onOpenSettings = onOpenSettings) }
            item { ApiWarningCard() }
            item { ApiCaptionCard(vm = vm) }
            item {
                ApiImagesCard(vm = vm) {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            }
            item { ApiBatchCard(vm = vm) }
            item { LogCard(vm = vm) }
        }
        ApiSendBar(vm = vm)
    }
}

@Composable
private fun ApiConfigCard(vm: MainViewModel, onOpenSettings: () -> Unit) {
    val configured = vm.apiUrl.trim().matches(Regex("^https://[^/\\s]+.*$"))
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
                    text = if (configured) "Metode MXP Feedback siap" else "Endpoint API belum valid",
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
                        "Endpoint: ${vm.apiUrl}\nBrand: ${vm.apiBrand.ifBlank { MxpApi.DEFAULT_BRAND }} • Brand token: tertanam\nFields: base64_image, caption, vip_key, hwid, brand, brand_token"
                    } else {
                        "Isi URL Endpoint yang diawali https:// di tab Pengaturan."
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
private fun ApiWarningCard() {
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
                text = "Tab ini mengirim gambar + caption berulang dengan metode MXP.Feedback (base64_image, caption, vip_key, hwid, brand, brand_token) ke endpoint yang kamu atur — bukan langsung ke Telegram. Gunakan hanya untuk chat milikmu atau penerima yang memberi izin.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
private fun ApiCaptionCard(vm: MainViewModel) {
    OutlinedTextField(
        value = vm.apiCaption,
        onValueChange = { if (it.length <= MainViewModel.API_CAPTION_MAX) vm.apiCaption = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Caption (HTML, opsional)") },
        placeholder = { Text("<b>Judul</b>\n<blockquote>Isi caption...</blockquote>") },
        minLines = 3,
        maxLines = 7,
        supportingText = {
            Text(
                "${vm.apiCaption.length}/${MainViewModel.API_CAPTION_MAX} karakter • opsional • tag HTML seperti <b>, <i>, <blockquote> didukung"
            )
        }
    )
}

@Composable
private fun ApiImagesCard(vm: MainViewModel, onPick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Gambar (wajib)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (vm.apiImages.isEmpty()) {
                            "Belum ada gambar — API mewajibkan minimal 1 gambar (otomatis dikonversi ke JPEG)."
                        } else {
                            "${vm.apiImages.size}/${MainViewModel.MAX_IMAGES} gambar dipilih — dikirim berurutan sebagai base64_image."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onPick,
                    enabled = vm.apiImages.size < MainViewModel.MAX_IMAGES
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

            if (vm.apiImages.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = vm.apiImages, key = { it.uri.toString() }) { img ->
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
                                    .clickable { vm.removeApiImage(img.uri) },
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
private fun ApiBatchCard(vm: MainViewModel) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = "Pengiriman berulang via API (spam)",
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
                text = "Jeda berlaku antar-putaran. Bila API membalas HTTP 429 dengan retry_after, aplikasi menunggu otomatis lalu mencoba lagi.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApiSendBar(vm: MainViewModel) {
    val count = vm.countText.toIntOrNull() ?: 0
    val imgCount = vm.apiImages.size
    val summary = when {
        count <= 0 -> "Lengkapi jumlah kirim terlebih dahulu."
        imgCount == 0 -> "$count putaran siap — pilih minimal 1 gambar."
        else -> "$count putaran × $imgCount gambar = ${count * imgCount} kirim via API"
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
            if (vm.isApiSending) {
                LinearProgressIndicator(
                    progress = {
                        if (vm.apiProgressTotal > 0) {
                            vm.apiProgressDone.toFloat() / vm.apiProgressTotal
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
                    text = "Diproses ${vm.apiProgressDone}/${vm.apiProgressTotal} • Berhasil ${vm.apiProgressDone - vm.apiProgressFailed} • Gagal ${vm.apiProgressFailed}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                vm.apiFormError?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (vm.isApiSending) {
                Button(
                    onClick = vm::stopApiSending,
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
                    Text("Stop Pengiriman API", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = vm::startApiSending,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Kirim via API", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
