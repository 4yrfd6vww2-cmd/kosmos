package com.yulia.kosmos

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.yulia.kosmos.core.CosmosController
import com.yulia.kosmos.service.CosmosAccessibilityService
import com.yulia.kosmos.service.FloatingOverlayService
import com.yulia.kosmos.ui.bubble.BubbleState
import com.yulia.kosmos.ui.bubble.CosmosBubble
import com.yulia.kosmos.ui.screens.SettingsScreen
import com.yulia.kosmos.ui.theme.KosmosTheme
import com.yulia.kosmos.ui.theme.cosmosThemes
import com.yulia.kosmos.util.Prefs

class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        CosmosController.init(this)

        setContent {
            var themeIndex by remember { mutableStateOf(prefs.themeIndex) }
            val theme = cosmosThemes.getOrElse(themeIndex) { cosmosThemes[0] }
            KosmosTheme(theme) {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onOpenSettings = { nav.navigate("settings") },
                            onOpenChat = { nav.navigate("chat") },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            prefs = prefs,
                            onThemeChanged = { themeIndex = it },
                            onBack = { nav.popBackStack() },
                        )
                    }
                    composable("chat") {
                        ChatScreen(onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }

    @Composable
    private fun HomeScreen(onOpenSettings: () -> Unit, onOpenChat: () -> Unit) {
        val notifPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) {}
        var micGranted by remember { mutableStateOf(hasMicPermission()) }
        val audioPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted -> micGranted = granted }

        var overlayGranted by remember { mutableStateOf(hasOverlayPermission()) }
        var accessibilityGranted by remember { mutableStateOf(hasAccessibilityPermission()) }

        // Re-check whenever the user comes back from a system settings screen.
        LaunchedEffect(Unit) {
            overlayGranted = hasOverlayPermission()
            accessibilityGranted = hasAccessibilityPermission()
            micGranted = hasMicPermission()
        }

        Scaffold { padding ->
            Column(
                modifier = Modifier
                    .padding(padding)
                    .padding(24.dp)
                    .fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                Spacer(Modifier.height(24.dp))
                Text("kosmoc", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Голосовой и текстовый ассистент для планшета",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
                )
                Spacer(Modifier.height(28.dp))

                PermissionRow(
                    label = "Поверх других окон (всплывающая иконка)",
                    granted = overlayGranted
                ) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                PermissionRow(
                    label = "Специальные возможности (управление устройством)",
                    granted = accessibilityGranted
                ) {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                PermissionRow(
                    label = "Микрофон (голос «kosmoc, сюда»)",
                    // This used to always show granted=true regardless of
                    // the actual runtime permission state — so if it was
                    // never really granted, the app looked fine here while
                    // every voice listener silently failed on every attempt.
                    // That's the most likely reason it seemed "completely
                    // deaf" rather than just inaccurate.
                    granted = micGranted
                ) {
                    audioPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermissionRow(label = "Уведомления", granted = true) {
                        notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { FloatingOverlayService.start(this@MainActivity) },
                    enabled = overlayGranted,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Запустить kosmoc") }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onOpenChat, modifier = Modifier.fillMaxWidth()) {
                    Text("Открыть чат")
                }

                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onOpenSettings) { Text("Настройки") }

                if (prefs.mockMode) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Сейчас включён тестовый режим (без реального API-ключа DeepSeek).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }

    @Composable
    private fun PermissionRow(label: String, granted: Boolean, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (granted) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
            )
            Spacer(Modifier.width(10.dp))
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (!granted) {
                TextButton(onClick = onClick) { Text("Включить") }
            }
        }
    }

    private fun hasMicPermission(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this)

    private fun hasAccessibilityPermission(): Boolean {
        val manager = getSystemService(ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        return enabled.any { it.resolveInfo.serviceInfo.packageName == packageName }
            || CosmosAccessibilityService.instance != null
    }

    @Composable
    private fun ChatScreen(onBack: () -> Unit) {
        // "Открыть чат" from inside the app should land straight on the chat
        // view, ready to type — no listening step first. The listening
        // animation stays reserved for the voice-wake path in
        // FloatingOverlayService; requestOpen()'s brief LISTENING->CHAT
        // delay was never meant for this entry point, just borrowed from it.
        LaunchedEffect(Unit) { CosmosController.state.value = BubbleState.CHAT }
        val messages by CosmosController.messages.collectAsStateWithLifecycle()
        val theme = cosmosThemes.getOrElse(prefs.themeIndex) { cosmosThemes[0] }

        Scaffold { padding ->
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CosmosBubble(
                    state = BubbleState.CHAT,
                    iconSizeDp = prefs.iconSizeDp,
                    themeStart = Color(theme.colorStart),
                    themeEnd = Color(theme.colorEnd),
                    messages = messages,
                    draggable = false,
                    onTap = {},
                    onSendText = { CosmosController.send(it) },
                    onClose = {
                        CosmosController.collapse()
                        onBack()
                    },
                )
            }
        }
    }
}
