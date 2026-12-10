package com.yulia.kosmos.ui.screens

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.yulia.kosmos.root.RootShellExecutor
import com.yulia.kosmos.ui.theme.cosmosThemes
import com.yulia.kosmos.util.Prefs
import com.yulia.kosmos.util.RootUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class InstalledApp(val label: String, val packageName: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: Prefs,
    onThemeChanged: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var iconSize by remember { mutableFloatStateOf(prefs.iconSizeDp.toFloat()) }
    var themeIndex by remember { mutableStateOf(prefs.themeIndex) }
    var hiddenApps by remember { mutableStateOf(prefs.hiddenApps()) }
    var apiKey by remember { mutableStateOf(prefs.apiKey.orEmpty()) }
    var gigaChatKey by remember { mutableStateOf(prefs.gigaChatAuthKey.orEmpty()) }
    var provider by remember { mutableStateOf(prefs.provider) }
    var mockMode by remember { mutableStateOf(prefs.mockMode) }
    var rootMode by remember { mutableStateOf(prefs.rootModeEnabled) }
    // isDeviceRooted() only checks that an `su` binary exists on the device —
    // that's not the same as this app actually being granted root. rootGranted
    // tracks the real, checked answer: null = not checked yet / checking now,
    // true/false = what `su -c id` actually returned.
    val isRooted = remember { RootUtils.isDeviceRooted() }
    var rootGranted by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()

    fun verifyRootAccess() {
        rootGranted = null
        scope.launch {
            val granted = withContext(Dispatchers.IO) { RootShellExecutor.hasRootAccess() }
            rootGranted = granted
        }
    }

    LaunchedEffect(isRooted, rootMode) {
        if (isRooted && rootMode) verifyRootAccess()
    }

    val apps = remember {
        val pm = context.packageManager
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledApp(it.loadLabel(pm).toString(), it.packageName) }
            .sortedBy { it.label.lowercase() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Настройки kosmoc") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 20.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                SectionTitle("Провайдер ИИ")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = provider == Prefs.PROVIDER_DEEPSEEK,
                        onClick = {
                            provider = Prefs.PROVIDER_DEEPSEEK
                            prefs.provider = Prefs.PROVIDER_DEEPSEEK
                        },
                        label = { Text("DeepSeek") }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = provider == Prefs.PROVIDER_GIGACHAT,
                        onClick = {
                            provider = Prefs.PROVIDER_GIGACHAT
                            prefs.provider = Prefs.PROVIDER_GIGACHAT
                        },
                        label = { Text("GigaChat (бесплатно)") }
                    )
                }
                Spacer(Modifier.height(12.dp))

                if (provider == Prefs.PROVIDER_GIGACHAT) {
                    OutlinedTextField(
                        value = gigaChatKey,
                        onValueChange = {
                            gigaChatKey = it
                            prefs.gigaChatAuthKey = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Ключ авторизации (base64) из кабинета Sber") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "developers.sber.ru → GigaChat API → создать проект → " +
                            "\"Сгенерировать новый Client Secret\" → скопировать строку " +
                            "\"Авторизационные данные\" целиком и вставить сюда. Бесплатно " +
                            "для физлиц по умолчанию (scope GIGACHAT_API_PERS).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                } else {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = {
                            apiKey = it
                            prefs.apiKey = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("sk-...") },
                        singleLine = true
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = mockMode, onCheckedChange = {
                        mockMode = it
                        prefs.mockMode = it
                    })
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (mockMode) "Тестовый режим (без реальных запросов)"
                        else "Боевой режим — используется реальный ответ"
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionTitle("Root-режим")
                if (isRooted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = rootMode, onCheckedChange = {
                            rootMode = it
                            prefs.rootModeEnabled = it
                            if (it) verifyRootAccess() else rootGranted = null
                        })
                        Spacer(Modifier.width(8.dp))
                        Text(if (rootMode) "Включён" else "Выключен")
                    }
                    Spacer(Modifier.height(4.dp))
                    // The switch above only toggles the app's own preference.
                    // This line is the one that reflects whether su actually
                    // granted access — these are two different things, which
                    // is exactly what was confusing before this check existed.
                    if (rootMode) {
                        val (statusText, statusColor) = when (rootGranted) {
                            null -> "Проверяю доступ root…" to MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                            true -> "Доступ root подтверждён (su ответил)" to Color(0xFF4CAF50)
                            false -> "Root НЕ выдан: su не ответил или доступ отклонён — открой " +
                                "менеджер root (Magisk / KernelSU / APatch) и разреши доступ для kosmoc, " +
                                "затем нажми ещё раз" to MaterialTheme.colorScheme.error
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(statusText, style = MaterialTheme.typography.bodySmall, color = statusColor)
                            if (rootGranted == false) {
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = { verifyRootAccess() }) { Text("Проверить снова") }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        "Добавляет ввод через shell (нажатия, текст, запуск приложений) " +
                            "для случаев, где обычные Специальные возможности не срабатывают. " +
                            "Прямой доступ к базе Telegram и хуки через LSPosed сюда пока не " +
                            "входят — это отдельная, более сложная задача на будущее.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                } else {
                    Text(
                        "Рут на этом устройстве не обнаружен — доступен только обычный режим.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionTitle("Размер иконки")
                Slider(
                    value = iconSize,
                    onValueChange = {
                        iconSize = it
                        prefs.iconSizeDp = it.toInt()
                    },
                    valueRange = 40f..88f,
                )
                Text("${iconSize.toInt()} dp", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionTitle("Тема")
                Row(modifier = Modifier.fillMaxWidth()) {
                    cosmosThemes.forEachIndexed { index, theme ->
                        val selected = index == themeIndex
                        Box(
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(44.dp)
                                .then(
                                    if (selected) Modifier.border(
                                        androidx.compose.foundation.BorderStroke(2.dp, Color.White),
                                        shape = androidx.compose.foundation.shape.CircleShape
                                    ) else Modifier
                                )
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(theme.colorStart), Color(theme.colorEnd))
                                    )
                                )
                                .clickable {
                                    themeIndex = index
                                    prefs.themeIndex = index
                                    onThemeChanged(index)
                                }
                        )
                    }
                }
                Text(
                    cosmosThemes.getOrNull(themeIndex)?.name.orEmpty(),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(24.dp))
            }

            item {
                SectionTitle("Скрыть иконку в приложениях")
                Text(
                    "Где отмечено — плавающая иконка не показывается. Чат всё равно " +
                        "доступен из самого kosmoc.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
                Spacer(Modifier.height(8.dp))
            }

            items(apps) { app ->
                val hidden = hiddenApps.contains(app.packageName)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(app.label, modifier = Modifier.weight(1f))
                    Checkbox(
                        checked = hidden,
                        onCheckedChange = { checked ->
                            prefs.setAppHidden(app.packageName, checked)
                            hiddenApps = prefs.hiddenApps()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
}
