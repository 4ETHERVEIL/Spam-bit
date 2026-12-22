package com.tgsender.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tgsender.app.ApiMode
import com.tgsender.app.FeedbackApi
import com.tgsender.app.MainViewModel

@Composable
fun SettingsScreen(vm: MainViewModel) {
    var showToken by rememberSaveable { mutableStateOf(false) }
    var showApiKey by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Panduan singkat
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Text(
                    text = "Cara menyiapkan bot",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                GuideStep("1", "Buat bot di @BotFather di Telegram, kirim /newbot, lalu salin tokennya.")
                GuideStep("2", "Kirim /start ke bot kamu (atau tambahkan bot ke grup/channel).")
                GuideStep("3", "Tempel Bot Token di bawah, lalu tekan \"Deteksi Chat ID\" atau isi Chat ID manual.")
            }
        }

        // Bot token
        OutlinedTextField(
            value = vm.token,
            onValueChange = vm::updateToken,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Bot Token") },
            placeholder = { Text("123456789:AAH...") },
            singleLine = true,
            visualTransformation = if (showToken) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { showToken = !showToken }) {
                    Icon(
                        imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showToken) "Sembunyikan token" else "Tampilkan token"
                    )
                }
            },
            supportingText = { Text("Token dari @BotFather. Disimpan lokal di perangkat ini.") }
        )

        // Chat ID
        OutlinedTextField(
            value = vm.chatId,
            onValueChange = vm::updateChatId,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Chat ID / @username") },
            placeholder = { Text("123456789, -1001234567890, atau @channel") },
            singleLine = true,
            supportingText = { Text("ID pribadi berupa angka. Grup/supergrup biasanya diawali -100.") }
        )

        // Tombol aksi
        Button(
            onClick = vm::testConnection,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = vm.token.isNotBlank() && vm.testState != MainViewModel.TestState.Loading
        ) {
            if (vm.testState == MainViewModel.TestState.Loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = LocalContentColor.current
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("Tes Koneksi Token")
        }

        OutlinedButton(
            onClick = vm::detectChatIds,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            enabled = vm.token.isNotBlank() && !vm.isDetecting
        ) {
            if (vm.isDetecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(8.dp))
            }
            Text("Deteksi Chat ID dari Pesan Terakhir")
        }

        // Hasil tes koneksi
        when (val state = vm.testState) {
            is MainViewModel.TestState.Success -> StatusBanner(state.text, isError = false)
            is MainViewModel.TestState.Error -> StatusBanner(state.text, isError = true)
            else -> Unit
        }

        // Hasil deteksi Chat ID
        vm.detectInfo?.let { info ->
            StatusBanner(info.text, isError = info.isError)
        }

        // Daftar chat terdeteksi
        if (vm.detectedChats.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Chat ditemukan",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    vm.detectedChats.take(10).forEach { (id, name) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = id,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (vm.chatId == id) {
                                Text(
                                    text = "✓ Dipakai",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                TextButton(onClick = { vm.updateChatId(id) }) {
                                    Text("Pakai")
                                }
                            }
                        }
                    }
                    if (vm.detectedChats.size > 10) {
                        Text(
                            text = "+${vm.detectedChats.size - 10} chat lain tidak ditampilkan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Pengaturan API (spam via API feedback upload)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Spam via API (feedback upload)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Kirim gambar + caption HTML berulang ke endpoint API (format dari file feedback upload: base64_image, caption, bot_token / brand_token).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = vm.apiUrl,
                    onValueChange = vm::updateApiUrl,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("URL Endpoint API") },
                    placeholder = { Text(FeedbackApi.DEFAULT_ENDPOINT) },
                    singleLine = true,
                    supportingText = { Text("Wajib diawali https://") }
                )
                OutlinedTextField(
                    value = vm.apiKey,
                    onValueChange = vm::updateApiKey,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Upload Key / bot_token") },
                    placeholder = { Text("64 karakter hex") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showApiKey) "Sembunyikan key" else "Tampilkan key"
                            )
                        }
                    },
                    supportingText = { Text("Minimal 16 karakter. Disimpan lokal, tidak pernah dicetak ke log.") }
                )
                Text(
                    text = "Mode pengiriman",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                ApiMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.updateApiMode(mode) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = vm.apiMode == mode,
                            onClick = { vm.updateApiMode(mode) }
                        )
                        Text(
                            text = when (mode) {
                                ApiMode.AUTO_FEEDBACK ->
                                    "AutoFeedback — field base64_image, caption, bot_token"
                                ApiMode.MXP_FEEDBACK ->
                                    "MXP Feedback — base64_image, caption, vip_key, hwid, brand, brand_token"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (vm.apiMode == ApiMode.MXP_FEEDBACK) {
                    OutlinedTextField(
                        value = vm.apiBrand,
                        onValueChange = vm::updateApiBrand,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Brand") },
                        placeholder = { Text(FeedbackApi.DEFAULT_BRAND) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = vm.apiVipKey,
                        onValueChange = vm::updateApiVipKey,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("VIP Key (opsional)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = vm.apiHwid,
                        onValueChange = vm::updateApiHwid,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("HWID (opsional)") },
                        singleLine = true
                    )
                }
            }
        }

        // Catatan keamanan
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Bot Token, Chat ID, dan Upload Key hanya disimpan di perangkat ini. Bot Token & Chat ID hanya dikirim ke api.telegram.org; Upload Key hanya dikirim ke URL endpoint API yang kamu isi sendiri. Jangan pernah menaruh token/key di source code atau repo GitHub.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun GuideStep(number: String, text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(22.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatusBanner(text: String, isError: Boolean) {
    val container = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    val content = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = container,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = content
            )
        }
    }
}
