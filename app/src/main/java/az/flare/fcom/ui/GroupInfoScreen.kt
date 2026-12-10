package az.flare.fcom.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.Directory
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.GroupMeta
import az.flare.fcom.data.GroupOps
import az.flare.fcom.data.ServerApi
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun queryNameSize(context: Context, uri: Uri): Pair<String, Long> {
    var name = "fayl"
    var size = 0L
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val s = c.getColumnIndex(OpenableColumns.SIZE)
            if (n >= 0) name = c.getString(n) ?: name
            if (s >= 0) size = c.getLong(s)
        }
    }
    return name to size
}

@Composable
internal fun GroupInfoScreen(
    conv: Conversation,
    onBack: () -> Unit,
    onAddMembers: () -> Unit,
    onLeave: () -> Unit
) {
    val context = LocalContext.current
    ContactPrefs.init(context)
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val me = remember { FireRepo.uid }
    val meta by remember(conv.id) { GroupOps.metaFlow(conv.id) }.collectAsState(initial = GroupMeta())
    val members by remember(conv.id) { GroupOps.membersFlow(conv.id) }.collectAsState(initial = emptyList())
    val isOwner = meta.owner == me
    var name by remember(meta.name) { mutableStateOf(meta.name) }
    var leave by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val names = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(members) {
        members.forEach { u ->
            if (u !in names) names[u] = try {
                Directory.nameOf(u)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                u.take(5)
            }
        }
    }
    val photo by produceState<File?>(null, meta.photo) {
        value = if (meta.photo.isBlank()) null else try {
            ServerApi.fetch(context, meta.photo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_SHORT).show()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    val (n, s) = queryNameSize(context, uri)
                    val id = ServerApi.upload(context, uri, n, s)
                    GroupOps.setPhoto(conv.id, id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast("Şəkil yüklənmədi")
                } finally {
                    busy = false
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Qrup məlumatı") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (photo != null) {
                    AsyncImage(
                        model = photo,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(CircleShape)
                    )
                } else {
                    AvatarCircle(meta.name.ifBlank { conv.title }, 96.dp)
                }
                if (isOwner) {
                    TextButton(onClick = { picker.launch("image/*") }, enabled = !busy) { Text("Şəkli dəyiş") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(meta.name.ifBlank { conv.title }, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("${members.size} üzv", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isOwner) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(40) },
                        label = { Text("Qrup adı") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                try {
                                    GroupOps.rename(conv.id, name)
                                    toast("Ad dəyişdi")
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    toast("Ad dəyişmədi")
                                }
                            }
                        },
                        enabled = name.isNotBlank() && name != meta.name,
                        colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black)
                    ) { Text("Saxla") }
                }
            }
            ListItem(
                headlineContent = { Text("Qrup kodu") },
                supportingContent = { Text(meta.code.ifBlank { conv.code }, color = Orange, fontWeight = FontWeight.Bold) },
                trailingContent = { TextButton(onClick = { clipboard.setText(AnnotatedString(meta.code.ifBlank { conv.code })); toast("Kod kopyalandı") }) { Text("Kopyala") } }
            )
            SwitchRow("Səssiz", ContactPrefs.isMuted(conv.id)) { ContactPrefs.setMuted(conv.id, it) }
            ChatLockSwitch(conv.id)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Üzvlər", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onAddMembers) { Text("Üzv əlavə et") }
            }
            members.forEach { u ->
                val display = if (u == me) "Mən" else (ContactPrefs.nickname(u) ?: names[u].orEmpty())
                ListItem(
                    headlineContent = { Text(display) },
                    supportingContent = if (u == meta.owner) ({ Text("Qrup sahibi") }) else null,
                    leadingContent = { AvatarCircle(display.ifBlank { "?" }, 36.dp) },
                    trailingContent = {
                        if (isOwner && u != me) {
                            IconButton(onClick = {
                                scope.launch {
                                    try {
                                        GroupOps.removeMember(conv.id, u)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        toast("Üzv çıxarılmadı")
                                    }
                                }
                            }) { Icon(Icons.Default.Close, null) }
                        }
                    }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onClick = { leave = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Qrupdan çıx", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (leave) {
        ConfirmBox("Qrupdan çıx", "${meta.name.ifBlank { conv.title }} qrupundan çıxacaqsan.", "Çıx", { leave = false }) {
            leave = false
            onLeave()
        }
    }
}
