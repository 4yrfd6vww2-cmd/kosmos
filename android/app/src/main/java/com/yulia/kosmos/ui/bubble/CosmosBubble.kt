package com.yulia.kosmos.ui.bubble

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yulia.kosmos.net.CosmosLine
import com.yulia.kosmos.voice.CommandListener

/** The three phases the bubble morphs through — identical whether it was
 *  opened by tap, by the "Космос, сюда" wake phrase, or from inside the app. */
enum class BubbleState { COLLAPSED, LISTENING, CHAT }

@Composable
fun CosmosBubble(
    state: BubbleState,
    iconSizeDp: Int,
    themeStart: Color,
    themeEnd: Color,
    messages: List<CosmosLine>,
    draggable: Boolean,
    onTap: () -> Unit,
    onSendText: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val collapsed = iconSizeDp.dp
    val width: Dp by animateDpAsState(
        targetValue = when (state) {
            BubbleState.COLLAPSED -> collapsed
            BubbleState.LISTENING -> 220.dp
            BubbleState.CHAT -> 300.dp
        },
        animationSpec = tween(420), label = "bubbleWidth"
    )
    val height: Dp by animateDpAsState(
        targetValue = when (state) {
            BubbleState.COLLAPSED -> collapsed
            BubbleState.LISTENING -> 140.dp
            BubbleState.CHAT -> 400.dp
        },
        animationSpec = tween(420), label = "bubbleHeight"
    )
    val corner: Dp by animateDpAsState(
        targetValue = if (state == BubbleState.COLLAPSED) collapsed / 2 else 28.dp,
        animationSpec = tween(420), label = "bubbleCorner"
    )

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(themeStart, themeEnd)))
    ) {
        when (state) {
            BubbleState.COLLAPSED -> CollapsedIcon(onTap)
            BubbleState.LISTENING -> ListeningContent()
            BubbleState.CHAT -> ChatContent(messages, onSendText, onClose)
        }
    }
}

@Composable
private fun BoxScope.CollapsedIcon(onTap: () -> Unit) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Color(0xFFF5F3FF))
        )
    }
}

@Composable
private fun BoxScope.ListeningContent() {
    val transition = rememberInfiniteTransition(label = "listening")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulse"
    )
    Column(
        modifier = Modifier.matchParentSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(48.dp * pulse)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.9f))
        )
        Spacer(Modifier.height(14.dp))
        Waveform()
        Spacer(Modifier.height(10.dp))
        Text(
            "«kosmoc, сюда»",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun Waveform() {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(verticalAlignment = Alignment.Bottom) {
        repeat(5) { i ->
            val h by transition.animateFloat(
                initialValue = 6f,
                targetValue = 22f,
                animationSpec = infiniteRepeatable(
                    tween(380 + i * 70), RepeatMode.Reverse
                ),
                label = "bar$i"
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .width(4.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.85f))
            )
        }
    }
}

@Composable
private fun BoxScope.ChatContent(
    messages: List<CosmosLine>,
    onSendText: (String) -> Unit,
    onClose: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val listState = rememberLazyListState()

    // Jump to the newest line whenever one arrives — otherwise a long
    // conversation just sits wherever it was, which is what looked like
    // the history being "stuck"/unscrollable before this was a LazyColumn.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun startVoiceInput() {
        if (listening) return
        listening = true
        CommandListener(context).listen { heard ->
            listening = false
            if (!heard.isNullOrBlank()) onSendText(heard)
        }
    }

    Column(modifier = Modifier.matchParentSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("kosmoc", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            TextButton(onClick = onClose) {
                Text("Свернуть", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(messages) { line ->
                Text(
                    text = if (line.isAction) "> ${line.text}" else line.text,
                    color = if (line.isAction) Color(0xFFBFF5C8) else Color.White,
                    fontSize = 13.sp
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { startVoiceInput() }) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = "Голосовой ввод",
                    tint = if (listening) Color(0xFFBFF5C8) else Color.White
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (listening) "Слушаю…" else "Скажи или напиши команду…") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (input.isNotBlank()) { onSendText(input); input = "" }
                }),
                singleLine = true
            )
            IconButton(onClick = {
                if (input.isNotBlank()) { onSendText(input); input = "" }
            }) {
                Icon(Icons.Filled.Send, contentDescription = "Отправить", tint = Color.White)
            }
        }
    }
}
