package az.flare.fcom.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.MessageOps
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import az.flare.fcom.AppConfig
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.Message
import az.flare.fcom.data.MsgKind
import az.flare.fcom.data.MsgStatus
import az.flare.fcom.data.ServerApi
import az.flare.fcom.profile.ProfileStore
import coil3.ImageLoader
import coil3.compose.AsyncImage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ChatDialog { CLEAR, BLOCK, REPORT, GROUP_CODE, LEAVE }

internal fun nowTime(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

internal fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conv: Conversation,
    blocked: Boolean,
    onBack: () -> Unit,
    onCall: (Boolean) -> Unit,
    onToggleBlock: () -> Unit,
    onAddMembers: () -> Unit,
    onLeaveGroup: () -> Unit,
    onOpenInfo: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val messages by remember(conv.id) { FireRepo.messagesFlow(conv) }.collectAsState(initial = emptyList())
    val peerTyping by remember(conv.id) { FireRepo.typingFlow(conv) }.collectAsState(initial = false)
    val myName = remember { ProfileStore(context).load().let { it.name.ifBlank { it.code } } }
    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<ChatDialog?>(null) }
    var showGifs by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    ContactPrefs.init(context)
    var actionFor by remember { mutableStateOf<Message?>(null) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var forwardMsg by remember { mutableStateOf<Message?>(null) }
    var searchQuery by remember { mutableStateOf<String?>(null) }
    val shownMessages = searchQuery?.takeIf { it.isNotBlank() }
        ?.let { q -> messages.filter { it.text.contains(q, ignoreCase = true) } } ?: messages
    var elapsed by remember { mutableLongStateOf(0L) }
    val listState = rememberLazyListState()
    val recorder = remember { VoiceRecorder(context) }
    val player = remember { VoicePlayer() }
    val gifLoader = rememberGifLoader()
    val shift by rememberInfiniteTransition(label = "bubble").animateFloat(
        initialValue = 0f,
        targetValue = 500f,
        animationSpec = infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Reverse),
        label = "shift"
    )

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun send(kind: MsgKind, text: String = "", url: String = "") {
        scope.launch {
            try {
                FireRepo.send(conv, kind, text, url, 0L, 0L, myName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("Mesaj göndərilmədi")
            }
        }
    }

    fun uploadAndSend(kind: MsgKind, uri: Uri, name: String, size: Long, durationMs: Long, local: File?) {
        scope.launch {
            uploading = true
            try {
                val id = ServerApi.upload(context, uri, name, size)
                local?.renameTo(ServerApi.localFile(context, id))
                FireRepo.send(conv, kind, if (kind == MsgKind.FILE) name else "", id, durationMs, size, myName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Göndərilmədi")
            }
            uploading = false
        }
    }

    fun finishRecording(sendIt: Boolean) {
        recording = false
        if (!sendIt) {
            recorder.cancel()
            return
        }
        val result = recorder.stop()
        if (result == null || result.second < 500) {
            toast("Səs çox qısadır")
            return
        }
        val file = File(result.first)
        uploadAndSend(
            MsgKind.VOICE,
            Uri.fromFile(file),
            "voice.m4a",
            file.length(),
            minOf(result.second, AppConfig.MAX_VOICE_MS),
            file
        )
    }

    fun startRecording() {
        player.release()
        if (recorder.start()) {
            elapsed = 0L
            recording = true
        } else {
            toast("Qeydə başlamaq alınmadı")
        }
    }

    fun addFile(uri: Uri) {
        var name = "fayl"
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0) name = c.getString(n) ?: name
                if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
            }
        }
        when {
            size <= 0 -> toast("Fayl ölçüsü oxunmadı")
            size > AppConfig.MAX_FILE_BYTES -> toast("Fayl 300 MB-dan böyükdür")
            else -> uploadAndSend(MsgKind.FILE, uri, name, size, 0L, null)
        }
    }

    fun playVoice(m: Message) {
        scope.launch {
            try {
                player.toggle(ServerApi.fetch(context, m.url).absolutePath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("Səs yüklənmədi")
            }
        }
    }

    fun openFile(m: Message) {
        scope.launch {
            try {
                ServerApi.downloadToDevice(context, m.url, m.text)
                toast("Yükləmə başladı")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(e.message ?: "Yüklənmədi")
            }
        }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else toast("Mikrofon icazəsi lazımdır")
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addFile(uri)
    }

    DisposableEffect(Unit) {
        onDispose {
            recorder.cancel()
            player.release()
            FireRepo.setTyping(conv, false)
        }
    }
    BackHandler { if (recording) finishRecording(false) else onBack() }

    LaunchedEffect(recording) {
        if (recording) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                elapsed = SystemClock.elapsedRealtime() - start
                if (elapsed >= AppConfig.MAX_VOICE_MS) {
                    finishRecording(true)
                    break
                }
                delay(200)
            }
        }
    }
    LaunchedEffect(player.playing) {
        while (player.playing) {
            player.tick()
            delay(100)
        }
    }
    LaunchedEffect(messages) { FireRepo.markRead(conv, messages) }
    LaunchedEffect(input) {
        if (input.isBlank()) {
            FireRepo.setTyping(conv, false)
        } else {
            FireRepo.setTyping(conv, true)
            delay(2500)
            FireRepo.setTyping(conv, false)
        }
    }
    LaunchedEffect(messages.size, peerTyping) {
        val last = messages.size - 1 + if (peerTyping) 1 else 0
        if (last >= 0) listState.animateScrollToItem(last)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column(Modifier.clickable { onOpenInfo() }) {
                        Text(ContactPrefs.nickname(conv.otherUid ?: "") ?: conv.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        conv.otherUid?.let { PresenceText(it) }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (recording) finishRecording(false) else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                    }
                },
                actions = {
                    if (!conv.isGroup) {
                        IconButton(onClick = { onCall(false) }, enabled = !blocked) { Icon(Icons.Default.Call, null) }
                    }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, null) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (conv.isGroup) {
                            DropdownMenuItem(
                                text = { Text("Qrup kodu") },
                                leadingIcon = { Icon(Icons.Default.Groups, null) },
                                onClick = { menu = false; dialog = ChatDialog.GROUP_CODE }
                            )
                            DropdownMenuItem(
                                text = { Text("Üzv əlavə et") },
                                leadingIcon = { Icon(Icons.Default.PersonAdd, null) },
                                onClick = { menu = false; onAddMembers() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Video zəng") },
                                leadingIcon = { Icon(Icons.Default.Videocam, null) },
                                enabled = !blocked,
                                onClick = { menu = false; onCall(true) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Mesajlarda axtar") },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            onClick = { menu = false; searchQuery = "" }
                        )
                        DropdownMenuItem(
                            text = { Text("Çatı təmizlə") },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menu = false; dialog = ChatDialog.CLEAR }
                        )
                        if (conv.isGroup) {
                            DropdownMenuItem(
                                text = { Text("Qrupdan çıx") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, null) },
                                onClick = { menu = false; dialog = ChatDialog.LEAVE }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(if (blocked) "Blokdan çıxar" else "Blokla") },
                                leadingIcon = { Icon(Icons.Default.Block, null) },
                                onClick = {
                                    menu = false
                                    if (blocked) onToggleBlock() else dialog = ChatDialog.BLOCK
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Şikayət et") },
                            leadingIcon = { Icon(Icons.Default.Flag, null) },
                            onClick = { menu = false; dialog = ChatDialog.REPORT }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            WallpaperLayer()
            searchQuery?.let { q ->
                OutlinedTextField(
                    value = q,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Mesajlarda axtar") },
                    trailingIcon = { IconButton(onClick = { searchQuery = null }) { Icon(Icons.Default.Close, null) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            Column(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(shownMessages, key = { it.id }) { m ->
                        Column(
                            Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { actionFor = m }),
                            horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start
                        ) {
                            if (m.replyTo.isNotBlank()) ReplyQuote(m.replyTo)
                            MessageBubble(
                                m = m,
                                shift = shift,
                                player = player,
                                loader = gifLoader,
                                showSender = conv.isGroup && !m.mine,
                                onPlay = { playVoice(m) },
                                onOpenFile = { openFile(m) }
                            )
                            ReactionsRow(m)
                        }
                    }
                    if (peerTyping) item { TypingIndicator() }
                }
                if (uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
                replyTo?.let { ReplyBar(previewOf(it)) { replyTo = null } }
                when {
                    blocked -> BlockedBar(onToggleBlock)
                    recording -> RecordingBar(
                        elapsed = elapsed,
                        onCancel = { finishRecording(false) },
                        onSend = { finishRecording(true) }
                    )
                    else -> MessageBar(
                        value = input,
                        onChange = { input = it },
                        onSend = {
                            val text = input.trim()
                            if (text.isNotEmpty()) {
                                val quoted = replyTo
                                if (quoted != null) {
                                    scope.launch {
                                        try {
                                            MessageOps.sendReply(conv, text, previewOf(quoted), myName)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            toast("Mesaj göndərilmədi")
                                        }
                                    }
                                    replyTo = null
                                } else {
                                    send(MsgKind.TEXT, text = text)
                                }
                                input = ""
                            }
                        },
                        onAttach = { filePicker.launch(arrayOf("*/*")) },
                        onGif = { showGifs = true },
                        onMic = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) startRecording() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
                }
            }
        }
    }

    if (showGifs) {
        GifPicker(
            loader = gifLoader,
            onDismiss = { showGifs = false },
            onPick = { url ->
                send(MsgKind.GIF, url = url)
                showGifs = false
            }
        )
    }
    actionFor?.let { m ->
        MessageActionDialog(
            m = m,
            onReact = { e ->
                actionFor = null
                scope.launch { runCatching { MessageOps.react(conv, m.id, e, m.reactions[FireRepo.uid]) } }
            },
            onReply = { replyTo = m; actionFor = null },
            onCopy = { clipboard.setText(AnnotatedString(m.text)); toast("Kopyalandı"); actionFor = null },
            onForward = { forwardMsg = m; actionFor = null },
            onDelete = {
                actionFor = null
                scope.launch { runCatching { MessageOps.delete(conv, m.id) }.onFailure { toast("Mesaj silinmədi") } }
            },
            onDismiss = { actionFor = null }
        )
    }
    forwardMsg?.let { m ->
        ForwardDialog(onDismiss = { forwardMsg = null }) { target ->
            forwardMsg = null
            scope.launch {
                runCatching { FireRepo.send(target, m.kind, m.text, m.url, m.durationMs, m.sizeBytes, myName) }
                    .onSuccess { toast("Yönləndirildi") }
                    .onFailure { toast("Yönləndirilmədi") }
            }
        }
    }
    when (dialog) {
        ChatDialog.CLEAR -> ConfirmDialog("Çatı təmizlə", "Bütün mesajlar bu cihazdakı çatdan silinəcək.", "Təmizlə", { dialog = null }) {
            messages.maxOfOrNull { it.ts }?.let { FireRepo.clearChat(conv, it) }
            dialog = null
        }
        ChatDialog.BLOCK -> ConfirmDialog("Blokla", "${conv.title} bloklanacaq.", "Blokla", { dialog = null }) {
            onToggleBlock()
            dialog = null
        }
        ChatDialog.LEAVE -> ConfirmDialog("Qrupdan çıx", "${conv.title} qrupundan çıxacaqsan.", "Çıx", { dialog = null }) {
            dialog = null
            onLeaveGroup()
        }
        ChatDialog.REPORT -> ReportDialog({ dialog = null }) { reason ->
            dialog = null
            scope.launch {
                try {
                    FireRepo.report(conv.otherUid ?: conv.id, conv.isGroup, reason)
                    toast("Şikayət göndərildi")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast("Şikayət göndərilmədi")
                }
            }
        }
        ChatDialog.GROUP_CODE -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Qrup kodu") },
            text = {
                Text(
                    conv.code,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = Orange
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(conv.code))
                    toast("Kod kopyalandı")
                    dialog = null
                }) { Text("Kopyala") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Bağla") } }
        )
        null -> Unit
    }
}

@Composable
private fun WallpaperLayer() {
    val wallpaper = AppSettings.wallpaper
    val path = AppSettings.wallpaperPath
    when (wallpaper) {
        Wallpaper.NONE -> Unit
        Wallpaper.CUSTOM -> {
            val bitmap = remember(path) { path?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.6f,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        else -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(wallpaper.colors)))
    }
}

@Composable
private fun MessageBubble(
    m: Message,
    shift: Float,
    player: VoicePlayer,
    loader: ImageLoader,
    showSender: Boolean,
    onPlay: () -> Unit,
    onOpenFile: () -> Unit
) {
    val brush: Brush = if (m.mine) {
        Brush.linearGradient(
            colors = listOf(Orange, DeepOrange, Orange),
            start = Offset(shift, 0f),
            end = Offset(shift + 500f, 500f),
            tileMode = TileMode.Mirror
        )
    } else SolidColor(MaterialTheme.colorScheme.surfaceVariant)
    val textColor = if (m.mine) Color.White else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(
        topStart = 16.dp,
        topEnd = 16.dp,
        bottomStart = if (m.mine) 16.dp else 4.dp,
        bottomEnd = if (m.mine) 4.dp else 16.dp
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier
                .widthIn(max = 290.dp)
                .clip(shape)
                .background(brush)
                .padding(horizontal = if (m.kind == MsgKind.GIF) 4.dp else 12.dp, vertical = 7.dp)
        ) {
            if (showSender && m.senderName.isNotBlank()) {
                Text(m.senderName, color = Orange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            when (m.kind) {
                MsgKind.TEXT -> Text(m.text, color = textColor, fontSize = 16.sp)
                MsgKind.GIF -> AsyncImage(
                    model = m.url,
                    contentDescription = null,
                    imageLoader = loader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(190.dp).clip(RoundedCornerShape(12.dp))
                )
                MsgKind.VOICE -> VoiceContent(m, player, textColor, onPlay)
                MsgKind.FILE -> Row(
                    Modifier.clickable(onClick = onOpenFile),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Description, null, tint = textColor, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(m.text, color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
                        Text(formatSize(m.sizeBytes), color = textColor.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                Text(m.time, color = textColor.copy(alpha = 0.7f), fontSize = 11.sp)
                if (m.mine) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (m.status == MsgStatus.SENT) "✓" else "✓✓",
                        color = if (m.status == MsgStatus.READ) Color(0xFF4FC3F7) else Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceContent(m: Message, player: VoicePlayer, textColor: Color, onPlay: () -> Unit) {
    val context = LocalContext.current
    val active = player.currentPath == ServerApi.localFile(context, m.url).absolutePath
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPlay, modifier = Modifier.size(38.dp)) {
            Icon(
                if (active && player.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = textColor
            )
        }
        Column(Modifier.width(120.dp)) {
            LinearProgressIndicator(
                progress = { if (active) player.progress else 0f },
                modifier = Modifier.fillMaxWidth(),
                color = textColor,
                trackColor = textColor.copy(alpha = 0.3f)
            )
            Text(formatDuration(m.durationMs), color = textColor.copy(alpha = 0.8f), fontSize = 11.sp)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = when (player.speed) {
                1.5f -> "1.5x"
                2f -> "2x"
                else -> "1x"
            },
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    player.setSpeed(
                        when (player.speed) {
                            1f -> 1.5f
                            1.5f -> 2f
                            else -> 1f
                        }
                    )
                }
                .padding(6.dp)
        )
    }
}

@Composable
private fun TypingIndicator() {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        repeat(3) { i ->
            val a by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 600, delayMillis = i * 150), RepeatMode.Reverse),
                label = "dot$i"
            )
            Box(Modifier.size(7.dp).alpha(a).background(Orange, CircleShape))
        }
    }
}

@Composable
private fun MessageBar(
    value: String,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    onGif: () -> Unit,
    onMic: () -> Unit
) {
    val hasText = value.isNotBlank()
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onAttach) { Icon(Icons.Default.AttachFile, null) }
        TextButton(onClick = onGif, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text("GIF", fontWeight = FontWeight.Bold, color = Orange)
        }
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Mesaj") },
            shape = RoundedCornerShape(24.dp),
            maxLines = 4
        )
        Spacer(Modifier.width(6.dp))
        IconButton(
            onClick = if (hasText) onSend else onMic,
            modifier = Modifier.size(48.dp).background(AccentBrush, CircleShape)
        ) {
            Icon(
                if (hasText) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic,
                contentDescription = null,
                tint = Color.White
            )
        }
    }
}

@Composable
private fun RecordingBar(elapsed: Long, onCancel: () -> Unit, onSend: () -> Unit) {
    val alpha by rememberInfiniteTransition(label = "rec").animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "recAlpha"
    )
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onCancel) {
            Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
        }
        Box(Modifier.size(10.dp).alpha(alpha).background(Color(0xFFE53935), CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(
            "${formatDuration(elapsed)} / ${formatDuration(AppConfig.MAX_VOICE_MS)}",
            modifier = Modifier.weight(1f),
            fontSize = 16.sp
        )
        IconButton(onClick = onSend, modifier = Modifier.size(48.dp).background(AccentBrush, CircleShape)) {
            Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.White)
        }
    }
}

@Composable
private fun BlockedBar(onUnblock: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Kontakt bloklanıb", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onUnblock) { Text("Blokdan çıxar") }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}

@Composable
private fun ReportDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val reasons = listOf("Spam", "Təhqir və ya təcavüz", "Saxta hesab", "Digər")
    var selected by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Şikayət et") },
        text = {
            Column {
                reasons.forEach { reason ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = reason },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == reason, onClick = { selected = reason })
                        Text(reason)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { selected?.let(onConfirm) }, enabled = selected != null) { Text("Göndər") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}
