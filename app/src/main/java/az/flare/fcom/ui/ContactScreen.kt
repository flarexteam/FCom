package az.flare.fcom.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.Directory
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.MsgKind
import az.flare.fcom.data.ServerApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ConfirmBox(title: String, text: String, confirm: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onOk) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}

@Composable
internal fun ReasonBox(onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Şikayət et") },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it.take(300) },
                label = { Text("Səbəb") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onSend(reason.trim()) }, enabled = reason.isNotBlank()) { Text("Göndər") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}

private enum class ContactDialog { CLEAR, BLOCK, REPORT }

@Composable
internal fun ContactScreen(
    conv: Conversation,
    blocked: Boolean,
    onBack: () -> Unit,
    onCall: (Boolean) -> Unit,
    onToggleBlock: () -> Unit
) {
    val context = LocalContext.current
    ContactPrefs.init(context)
    val scope = rememberCoroutineScope()
    val uid = conv.otherUid ?: return
    val messages by remember(conv.id) { FireRepo.messagesFlow(conv) }.collectAsState(initial = emptyList())
    val profile by produceState<Map<String, String>>(emptyMap(), uid) {
        value = try {
            Directory.profile(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
    }
    var nick by remember(uid) { mutableStateOf(ContactPrefs.nickname(uid).orEmpty()) }
    var dialog by remember { mutableStateOf<ContactDialog?>(null) }
    val shownName = ContactPrefs.nickname(uid) ?: conv.title
    val files = messages.filter { it.kind == MsgKind.FILE }
    val gifs = messages.count { it.kind == MsgKind.GIF }
    val voices = messages.count { it.kind == MsgKind.VOICE }

    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_SHORT).show()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kontakt") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AvatarCircle(shownName, 96.dp)
                Spacer(Modifier.height(12.dp))
                Text(shownName, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (shownName != conv.title) Text(conv.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Kod: ${conv.code}", color = Orange, fontWeight = FontWeight.Bold)
                PresenceText(uid)
                profile["bio"]?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it)
                }
                listOf("instagram", "telegram", "website").forEach { k ->
                    profile[k]?.takeIf { it.isNotBlank() }?.let { Text("$k: $it", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { onCall(false) }, enabled = !blocked) {
                        Icon(Icons.Default.Call, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Zəng")
                    }
                    FilledTonalButton(onClick = { onCall(true) }, enabled = !blocked) {
                        Icon(Icons.Default.Videocam, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Video")
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = nick,
                    onValueChange = { nick = it.take(40) },
                    label = { Text("Kontakt adı") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { ContactPrefs.setNickname(uid, nick); toast("Yadda saxlandı") },
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black)
                ) { Text("Saxla") }
            }
            Spacer(Modifier.height(8.dp))
            SwitchRow("Sevimlilər", ContactPrefs.isFavorite(uid)) { ContactPrefs.setFavorite(uid, it) }
            SwitchRow("Səssiz", ContactPrefs.isMuted(uid)) { ContactPrefs.setMuted(uid, it) }
            ChatLockSwitch(uid)
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                "Media və fayllar  (fayl: ${files.size}, GIF: $gifs, səs: $voices)",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (files.isEmpty()) {
                Text("Fayl yoxdur", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
            files.takeLast(30).reversed().forEach { m ->
                ListItem(
                    headlineContent = { Text(m.text, maxLines = 1) },
                    supportingContent = { Text("${formatSize(m.sizeBytes)} • ${m.time}") },
                    leadingContent = { Icon(Icons.Default.Description, null) },
                    modifier = Modifier.clickable {
                        scope.launch {
                            try {
                                ServerApi.downloadToDevice(context, m.url, m.text)
                                toast("Fayl yükləndi")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast("Fayl yüklənmədi")
                            }
                        }
                    }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onClick = { dialog = ContactDialog.CLEAR }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Çatı təmizlə") }
            TextButton(
                onClick = { if (blocked) onToggleBlock() else dialog = ContactDialog.BLOCK },
                modifier = Modifier.padding(horizontal = 8.dp)
            ) { Text(if (blocked) "Blokdan çıxar" else "Blokla", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = { dialog = ContactDialog.REPORT }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Şikayət et", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    when (dialog) {
        ContactDialog.CLEAR -> ConfirmBox("Çatı təmizlə", "Bütün mesajlar bu cihazdakı çatdan silinəcək.", "Təmizlə", { dialog = null }) {
            messages.maxOfOrNull { it.ts }?.let { FireRepo.clearChat(conv, it) }
            dialog = null
        }

        ContactDialog.BLOCK -> ConfirmBox("Blokla", "$shownName bloklanacaq.", "Blokla", { dialog = null }) {
            onToggleBlock()
            dialog = null
        }

        ContactDialog.REPORT -> ReasonBox({ dialog = null }) { reason ->
            dialog = null
            scope.launch {
                try {
                    FireRepo.report(uid, false, reason)
                    toast("Şikayət göndərildi")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    toast("Şikayət göndərilmədi")
                }
            }
        }

        null -> Unit
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
