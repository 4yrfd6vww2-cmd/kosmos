package com.yulia.kosmos.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.yulia.kosmos.MainActivity
import com.yulia.kosmos.R
import com.yulia.kosmos.core.CosmosController
import com.yulia.kosmos.ui.bubble.BubbleState
import com.yulia.kosmos.ui.bubble.CosmosBubble
import com.yulia.kosmos.ui.theme.KosmosTheme
import com.yulia.kosmos.ui.theme.cosmosThemes
import com.yulia.kosmos.util.Prefs
import com.yulia.kosmos.voice.CommandListener
import com.yulia.kosmos.voice.WakeWordListener
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val CHANNEL_ID = "kosmos_overlay"
private const val NOTIFICATION_ID = 1

/**
 * Hosts the always-on-top floating bubble: a WindowManager overlay holding a
 * single ComposeView whose content is [CosmosBubble], driven entirely by
 * [CosmosController]'s shared state so tap and voice behave identically.
 * Also owns the [WakeWordListener] so "Космос, сюда" works with the icon
 * sitting collapsed and nothing tapped.
 */
class FloatingOverlayService : LifecycleService() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: Prefs
    private var overlayView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var wakeWordListener: WakeWordListener? = null
    private var commandListener: CommandListener? = null
    private lateinit var viewOwner: OverlayViewModelAndStateOwner

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        CosmosController.init(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        viewOwner = OverlayViewModelAndStateOwner(this)
        viewOwner.performRestore()

        startForeground(NOTIFICATION_ID, buildNotification())
        addOverlayView()

        wakeWordListener = WakeWordListener(this) {
            if (!isAppHiddenHere()) onWakePhraseHeard()
        }
        wakeWordListener?.start()

        // The wake-word loop and the real command capture both need the mic,
        // so only one runs at a time: resume listening for the wake phrase
        // once the bubble collapses again, and pause it while listening for
        // or acting on a command (voice or tap).
        lifecycleScope.launch {
            CosmosController.state.collect { state ->
                if (state == BubbleState.COLLAPSED) {
                    wakeWordListener?.start()
                } else {
                    wakeWordListener?.stop()
                }
            }
        }
    }

    /** Heard "kosmoc, сюда" — show the listening animation and actually wait
     *  (up to 15s, not the ~1-2s Android defaults to) for what she says next,
     *  since cutting the mic early is what made this feel broken before. */
    private fun onWakePhraseHeard() {
        // Stop it synchronously here rather than waiting for the state
        // collector below to react — that happens a tick later, and by then
        // the command-capture recognizer created just below was already
        // fighting the still-running wake-word one for the mic, which is
        // why commands often weren't heard at all.
        wakeWordListener?.stop()
        CosmosController.state.value = BubbleState.LISTENING
        val listener = CommandListener(this).also { commandListener = it }
        listener.listen { heard ->
            CosmosController.state.value = BubbleState.CHAT
            if (!heard.isNullOrBlank()) {
                CosmosController.send(heard)
            }
            // If nothing was heard in 15s, she lands in an open, empty chat
            // and can just type instead — not stuck or silently reset.
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        wakeWordListener?.stop()
        commandListener?.cancel()
        overlayView?.let { runCatching { windowManager.removeView(it) } }
        super.onDestroy()
    }

    private fun isAppHiddenHere(): Boolean {
        // Foreground-app awareness for the per-app hide list is completed by
        // CosmosAccessibilityService in a later pass; the overlay itself has
        // no reliable "current foreground package" signal without it.
        return false
    }

    private fun addOverlayView() {
        val size = prefs.iconSizeDp
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 32
            y = 300
        }
        params = lp

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@FloatingOverlayService)
            setViewTreeViewModelStoreOwner(viewOwner)
            setViewTreeSavedStateRegistryOwner(viewOwner)
            setContent {
                val state by CosmosController.state.collectAsStateWithLifecycle()
                val messages by CosmosController.messages.collectAsStateWithLifecycle()
                val theme = cosmosThemes.getOrElse(prefs.themeIndex) { cosmosThemes[0] }

                // Focusable only while chatting, so typing works but the rest
                // of the time taps pass through to whatever is underneath.
                LaunchedEffectFocus(state)

                KosmosTheme(theme) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.pointerInput(state) {
                            if (state == BubbleState.COLLAPSED) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    val p = params ?: return@detectDragGestures
                                    p.x += dragAmount.x.roundToInt()
                                    p.y += dragAmount.y.roundToInt()
                                    runCatching { windowManager.updateViewLayout(this@apply, p) }
                                }
                            }
                        }
                    ) {
                        CosmosBubble(
                            state = state,
                            iconSizeDp = prefs.iconSizeDp,
                            themeStart = androidx.compose.ui.graphics.Color(theme.colorStart),
                            themeEnd = androidx.compose.ui.graphics.Color(theme.colorEnd),
                            messages = messages,
                            draggable = true,
                            onTap = { CosmosController.requestOpen() },
                            onSendText = { CosmosController.send(it) },
                            onClose = { CosmosController.collapse() },
                        )
                    }
                }
            }
        }
        overlayView = view
        windowManager.addView(view, lp)
    }

    @androidx.compose.runtime.Composable
    private fun LaunchedEffectFocus(state: BubbleState) {
        androidx.compose.runtime.LaunchedEffect(state) {
            val p = params ?: return@LaunchedEffect
            val wantsFocus = state == BubbleState.CHAT
            val newFlags = if (wantsFocus) {
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            }
            if (p.flags != newFlags) {
                p.flags = newFlags
                overlayView?.let { runCatching { windowManager.updateViewLayout(it, p) } }
            }
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID, "kosmoc активен", NotificationManager.IMPORTANCE_MIN
            )
            manager.createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("kosmoc на связи")
            .setContentText("Скажи «kosmoc, сюда» или нажми на иконку")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }
}
