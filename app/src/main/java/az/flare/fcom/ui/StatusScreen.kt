package az.flare.fcom.ui

import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import az.flare.fcom.data.ChatItem
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.Directory
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.MsgKind
import az.flare.fcom.data.ServerApi
import az.flare.fcom.data.StatusItem
import az.flare.fcom.data.StatusRepo
import az.flare.fcom.data.formatListTime
import az.flare.fcom.profile.ProfileStore
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun OwnerName(owner: String, chats: List<ChatItem>, me: String): String {
    if (owner == me) return "Mən"
    chats.firstOrNull { it.id == owner }?.let { return ContactPrefs.nickname(owner) ?: it.title }
    val name by produceState(owner.take(5), owner) {
        value = try {
            Directory.nameOf(owner)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            owner.take(5)
        }
    }
    return name
}

@Composable
internal fun StatusTab(
    padding: PaddingValues,
    chats: List<ChatItem>,
    onCreate: () -> Unit,
    onView: (List<StatusItem>) -> Unit
) {
    ContactPrefs.init(LocalContext.current)
    val me = remember { FireRepo.uid }
    val all by remember { StatusRepo.flow() }.collectAsState(initial = emptyList())
    val contactIds = remember(chats) { chats.map { it.id }.toSet() + me }
    val mine = all.filter { it.owner == me }
    val ads = all.filter { it.cat == StatusRepo.AD && it.owner != me }.groupBy { it.owner }.values.toList()
    val daily = all.filter { it.cat == StatusRepo.DAILY && it.owner != me && it.owner in contactIds }
        .groupBy { it.owner }.values
        .sortedWith(compareByDescending<List<StatusItem>> { g -> g.any { !it.seen } }.thenByDescending { g -> g.maxOf { it.ts } })

    LazyColumn(Modifier.padding(padding).fillMaxSize()) {
        item {
            ListItem(
                headlineContent = { Text("Mənim statusum", fontWeight = FontWeight.SemiBold) },
                supportingContent = { Text(if (mine.isEmpty()) "Status əlavə et" else "${mine.size} status") },
                leadingContent = { AvatarCircle("M", 52.dp, ring = mine.isNotEmpty(), unseen = true) },
                trailingContent = { IconButton(onClick = onCreate) { Icon(Icons.Default.Add, null, tint = Orange) } },
                modifier = Modifier.clickable { if (mine.isEmpty()) onCreate() else onView(mine) }
            )
        }
        if (ads.isNotEmpty()) {
            item {
                Text(
                    "Reklam / Məhsul Tanıtımı",
                    color = Orange,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            items(ads, key = { "ad" + it.first().owner }) { g -> StatusRow(g, chats, me, onView) }
        }
        item {
            Text(
                "Gündəlik",
                color = Orange,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (daily.isEmpty()) {
            item {
                Text(
                    "Kontaktlarının statusu yoxdur",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        items(daily, key = { "d" + it.first().owner }) { g -> StatusRow(g, chats, me, onView) }
    }
}

@Composable
private fun StatusRow(group: List<StatusItem>, chats: List<ChatItem>, me: String, onView: (List<StatusItem>) -> Unit) {
    val owner = group.first().owner
    val name = OwnerName(owner, chats, me)
    ListItem(
        headlineContent = { Text(name, fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text("${group.size} status • ${formatListTime(group.maxOf { it.ts })}") },
        leadingContent = { AvatarCircle(name, 52.dp, ring = true, unseen = group.any { !it.seen }) },
        modifier = Modifier.clickable { onView(group) }
    )
}

@Composable
internal fun StatusCreatePage(onBack: () -> Unit, onPosted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var mime by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(StatusRepo.DAILY) }
    var hours by remember { mutableIntStateOf(24) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) {
            uri = u
            mime = context.contentResolver.getType(u).orEmpty()
        }
    }
    val canPost = !busy && (uri != null || text.isNotBlank())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Yeni status") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(500) },
                label = { Text(if (uri == null) "Status mətni" else "Başlıq (istəyə görə)") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { picker.launch("*/*") }) { Text(if (uri == null) "Şəkil və ya video seç" else "Faylı dəyiş") }
                if (uri != null) {
                    Text(if (mime.startsWith("video")) "Video seçilib" else "Şəkil seçilib", fontSize = 13.sp)
                    IconButton(onClick = { uri = null; mime = "" }) { Icon(Icons.Default.Close, null) }
                }
            }
            Text("Kateqoriya", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = cat == StatusRepo.DAILY, onClick = { cat = StatusRepo.DAILY }, label = { Text("Gündəlik") })
                FilterChip(selected = cat == StatusRepo.AD, onClick = { cat = StatusRepo.AD }, label = { Text("Reklam / Məhsul Tanıtımı") })
            }
            Text("Müddət", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 6, 12, 24, 34).forEach { h ->
                    FilterChip(selected = hours == h, onClick = { hours = h }, label = { Text("$h saat") })
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val u = uri
                            if (u == null) {
                                StatusRepo.post("TEXT", text.trim(), "", cat, hours)
                            } else {
                                val (n, s) = queryNameSize(context, u)
                                val id = ServerApi.upload(context, u, n, s)
                                StatusRepo.post(if (mime.startsWith("video")) "VIDEO" else "PHOTO", text.trim(), id, cat, hours)
                            }
                            onPosted()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Toast.makeText(context, "Status paylaşılmadı", Toast.LENGTH_SHORT).show()
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = canPost,
                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Paylaş") }
        }
    }
}

@Composable
internal fun StatusViewer(items: List<StatusItem>, chats: List<ChatItem>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = remember { FireRepo.uid }
    val myName = remember { ProfileStore(context).load().let { it.name.ifBlank { it.code } } }
    val live by remember { StatusRepo.flow() }.collectAsState(initial = items)
    val ids = remember(items) { items.map { it.id }.toSet() }
    val current = live.filter { it.id in ids }.ifEmpty { items }
    val pager = rememberPagerState(pageCount = { current.size })
    var reply by remember { mutableStateOf("") }
    var report by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)

    val item = current.getOrNull(pager.currentPage)
    LaunchedEffect(item?.id) { item?.let { StatusRepo.markSeen(it) } }
    if (current.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val s = current[page]
            when (s.kind) {
                "TEXT" -> Box(
                    Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Orange, DeepOrange))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.text, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                }

                else -> {
                    val file by produceState<File?>(null, s.url) {
                        value = try {
                            ServerApi.fetch(context, s.url)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val f = file
                        if (f == null) {
                            CircularProgressIndicator(color = Orange)
                        } else if (s.kind == "VIDEO") {
                            val active = pager.currentPage == page
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        setVideoURI(Uri.fromFile(f))
                                        setOnPreparedListener { mp -> mp.isLooping = true; if (active) start() }
                                    }
                                },
                                update = { v -> if (active) v.start() else v.pause() },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(model = f, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                        }
                        if (s.text.isNotBlank()) {
                            Text(
                                s.text,
                                color = Color.White,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp, start = 24.dp, end = 24.dp)
                                    .background(Color(0x88000000)).padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
        if (item != null) {
            val name = OwnerName(item.owner, chats, me)
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp).background(Color(0x66000000)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, null, tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(
                        "${formatListTime(item.ts)} • ${if (item.cat == StatusRepo.AD) "Reklam" else "Gündəlik"} • ${pager.currentPage + 1}/${current.size}",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 12.sp
                    )
                }
                if (item.owner != me) {
                    IconButton(onClick = { report = true }) { Icon(Icons.Default.Flag, null, tint = Color.White) }
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding()
                    .background(Color(0x66000000)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.owner == me) {
                    Text("Baxış: ${item.views}   Bəyənmə: ${item.likes}", color = Color.White, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    IconButton(onClick = { StatusRepo.delete(item) }) { Icon(Icons.Default.Delete, null, tint = Color.White) }
                } else {
                    OutlinedTextField(
                        value = reply,
                        onValueChange = { reply = it.take(300) },
                        placeholder = { Text("Cavab yaz", color = Color.White.copy(alpha = 0.7f)) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val text = reply.trim()
                            reply = ""
                            scope.launch {
                                try {
                                    FireRepo.send(
                                        Conversation(FireRepo.pairId(me, item.owner), name, false, item.owner, ""),
                                        MsgKind.TEXT, "Statusa cavab: $text", "", 0L, 0L, myName
                                    )
                                    Toast.makeText(context, "Cavab göndərildi", Toast.LENGTH_SHORT).show()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Cavab göndərilmədi", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = reply.isNotBlank()
                    ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = Orange) }
                    IconButton(onClick = { StatusRepo.toggleLike(item) }) {
                        Icon(
                            if (item.liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            null,
                            tint = if (item.liked) Color(0xFFFF4D4D) else Color.White
                        )
                    }
                }
            }
        }
    }
    if (report && item != null) {
        ReasonBox({ report = false }) { reason ->
            report = false
            scope.launch {
                try {
                    FireRepo.report(item.owner, false, "status: $reason")
                    Toast.makeText(context, "Şikayət göndərildi", Toast.LENGTH_SHORT).show()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, "Şikayət göndərilmədi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
