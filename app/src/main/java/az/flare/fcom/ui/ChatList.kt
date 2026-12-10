package az.flare.fcom.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.data.AddResult
import az.flare.fcom.data.ChatItem
import az.flare.fcom.data.ChatMeta
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.MetaRepo
import az.flare.fcom.data.MsgStatus
import az.flare.fcom.data.Presence
import az.flare.fcom.data.formatListTime
import az.flare.fcom.profile.ProfileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PresenceText(uid: String) {
    val text by remember(uid) { Presence.flow(uid) }.collectAsState(initial = "")
    if (text.isNotEmpty()) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (text == "onlayn") Orange else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun AvatarCircle(title: String, size: Dp = 44.dp, ring: Boolean = false, unseen: Boolean = true) {
    val inner = if (ring) size - 8.dp else size
    val ringModifier = if (ring) {
        Modifier.size(size).clip(CircleShape).background(
            if (unseen) Brush.linearGradient(listOf(Orange, DeepOrange)) else Brush.linearGradient(listOf(Color.Gray, Color.Gray))
        )
    } else Modifier.size(size)
    Box(ringModifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(inner).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Text(
                title.take(1).uppercase(),
                color = Orange,
                fontWeight = FontWeight.Bold,
                fontSize = (inner.value * 0.42f).sp
            )
        }
    }
}

@Composable
internal fun ChatsTabV2(
    chats: List<ChatItem>,
    blocked: Set<String>,
    padding: PaddingValues,
    onOpen: (String) -> Unit,
    onSearch: () -> Unit
) {
    val context = LocalContext.current
    ContactPrefs.init(context)
    val me = remember { FireRepo.uid }
    val metas: SnapshotStateMap<String, ChatMeta> = remember { mutableStateMapOf() }
    LaunchedEffect(chats.map { it.id }) {
        chats.forEach { c ->
            launch {
                MetaRepo.flow(Conversation(FireRepo.pairId(me, c.id), c.title, false, c.id, c.code))
                    .collect { metas[c.id] = it }
            }
        }
    }
    val sorted = chats.sortedWith(
        compareByDescending<ChatItem> { ContactPrefs.isFavorite(it.id) }
            .thenByDescending { metas[it.id]?.ts ?: 0L }
            .thenBy { it.title.lowercase() }
    )
    Column(Modifier.padding(padding).fillMaxSize()) {
        Surface(
            onClick = onSearch,
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null)
                Spacer(Modifier.width(12.dp))
                Text("Axtar", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (sorted.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Hələ çat yoxdur. Kodla kontakt əlavə etmək üçün + düyməsinə bas.",
                    modifier = Modifier.padding(32.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(sorted, key = { it.id }) { c ->
                    val meta = metas[c.id] ?: ChatMeta()
                    val name = ContactPrefs.nickname(c.id) ?: c.title
                    ListItem(
                        headlineContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                if (ContactPrefs.isFavorite(c.id)) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Default.Star, null, tint = Orange, modifier = Modifier.size(14.dp))
                                }
                                if (ContactPrefs.isLocked(c.id)) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(14.dp))
                                }
                            }
                        },
                        supportingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (c.id in blocked) {
                                    Text("Bloklanıb", color = MaterialTheme.colorScheme.error)
                                } else {
                                    if (meta.mine && meta.ts > 0) {
                                        Text(
                                            if (meta.status == MsgStatus.SENT) "✓ " else "✓✓ ",
                                            color = if (meta.status == MsgStatus.READ) Color(0xFF4FC3F7) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        if (ContactPrefs.isLocked(c.id)) "Kilidli çat" else meta.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        leadingContent = { AvatarCircle(name) },
                        trailingContent = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    formatListTime(meta.ts),
                                    fontSize = 12.sp,
                                    color = if (meta.unread > 0) Orange else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (meta.unread > 0) {
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(Orange, Color(0xFFFFC107)))),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            if (meta.unread > 99) "99+" else meta.unread.toString(),
                                            color = Color.Black,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp)
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.clickable { onOpen(c.id) }
                    )
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Lock, null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Bağlantı şifrələnib (TLS)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchPage(chats: List<ChatItem>, onBack: () -> Unit, onOpen: (String) -> Unit) {
    ContactPrefs.init(LocalContext.current)
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val shown = if (query.isBlank()) emptyList() else chats.filter {
        (ContactPrefs.nickname(it.id) ?: it.title).contains(query, true) || it.title.contains(query, true) ||
            it.code.contains(query, true)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Ad və ya kod") },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (query.isNotBlank() && shown.isEmpty()) {
                Text("Nəticə tapılmadı", modifier = Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn {
                items(shown, key = { it.id }) { c ->
                    val name = ContactPrefs.nickname(c.id) ?: c.title
                    ListItem(
                        headlineContent = { Text(name) },
                        supportingContent = { Text(c.code) },
                        leadingContent = { AvatarCircle(name) },
                        modifier = Modifier.clickable { onOpen(c.id) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddContactPage(onBack: () -> Unit, onAdded: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val myCode = remember { ProfileStore(context).load().code }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kontakt əlavə et") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).padding(24.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Əlavə etmək istədiyin istifadəçinin 5 simvollu kodunu daxil et.")
            OutlinedTextField(
                value = code,
                onValueChange = { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(5) },
                label = { Text("Kod") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth()
            )
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
            Button(
                onClick = {
                    loading = true
                    message = ""
                    scope.launch {
                        try {
                            when (val r = FireRepo.addContact(code)) {
                                is AddResult.Ok -> onAdded(r.uid)
                                AddResult.NotFound -> message = "Kod tapılmadı"
                                AddResult.Self -> message = "Bu sənin kodundur"
                                AddResult.Exists -> message = "Artıq əlavə olunub"
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            message = "Server ilə əlaqə yoxdur"
                        } finally {
                            loading = false
                        }
                    }
                },
                enabled = code.length == 5 && !loading,
                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Əlavə et") }
            Spacer(Modifier.height(16.dp))
            OutlinedCard(border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sənin kodun", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(myCode, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Orange)
                    }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(myCode)) }) { Text("Kopyala") }
                }
            }
        }
    }
}
