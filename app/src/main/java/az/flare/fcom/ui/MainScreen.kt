package az.flare.fcom.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Circle
import az.flare.fcom.call.CallActivity
import az.flare.fcom.call.CallManager
import az.flare.fcom.call.CallSetup
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Presence
import az.flare.fcom.data.StatusItem
import az.flare.fcom.data.chatKey
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import az.flare.fcom.data.AddResult
import az.flare.fcom.data.ChatItem
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.GroupItem
import az.flare.fcom.profile.ProfileScreen
import az.flare.fcom.profile.ProfileStore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch


data class CallItem(
    val id: Long, val name: String, val video: Boolean, val seconds: Long, val time: String,
    val peerUid: String = "", val incoming: Boolean = false, val answered: Boolean = true
)

private enum class HomeTab(val label: String, val icon: ImageVector) {
    CHATS("Çatlar", Icons.Default.Email),
    GROUPS("Qruplar", Icons.Default.Groups),
    STATUS("Status", Icons.Default.Circle),
    CALLS("Zənglər", Icons.Default.Call),
    PROFILE("Profil", Icons.Default.Person)
}

private enum class DialogType { ADD_CONTACT, GROUP_MENU, CREATE_GROUP, JOIN_GROUP }

private val CodeRegex = Regex("[A-Z0-9]{5}")

@Composable
fun MainScreen(
    onLogout: () -> Unit,
    defaultName: String = FirebaseAuth.getInstance().currentUser?.displayName.orEmpty()
) {
    val context = LocalContext.current
    ContactPrefs.init(context)
    var ready by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(attempt) {
        failed = false
        try {
            val store = ProfileStore(context)
            val local = store.load()
            val code = FireRepo.claimCode(local.code)
            if (code != local.code) store.setCode(code)
            val saved = store.load()
            if (saved.name.isBlank() && defaultName.isNotBlank()) {
                store.save(saved.copy(name = defaultName))
            } else {
                FireRepo.pushProfile(saved)
            }
            FirebaseMessaging.getInstance().token.addOnSuccessListener { FireRepo.saveToken(it) }
            ready = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
    }
    LaunchedEffect(ready) {
        if (ready && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (ready) HomeHost(onLogout) else Gate(failed) { attempt++ }
}

@Composable
private fun Gate(failed: Boolean, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Server ilə əlaqə yoxdur")
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black)
                ) { Text("Yenidən cəhd et") }
            }
        } else {
            CircularProgressIndicator(color = Orange)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeHost(onLogout: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = remember { FireRepo.uid }
    val chats by remember { FireRepo.contactsFlow() }.collectAsState(initial = emptyList())
    val groups by remember { FireRepo.groupsFlow() }.collectAsState(initial = emptyList())
    val blocked by remember { FireRepo.blockedFlow() }.collectAsState(initial = emptySet())
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var openId by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<DialogType?>(null) }
    var membersFor by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var unlockedId by remember { mutableStateOf<String?>(null) }
    var creatingStatus by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<List<StatusItem>?>(null) }
    val callLog = remember { mutableStateListOf<CallItem>() }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun startCall(uid: String?, name: String, video: Boolean) {
        if (uid.isNullOrEmpty()) {
            toast("Qrup zəngləri dəstəklənmir")
            return
        }
        context.startActivity(CallActivity.outgoing(context, uid, name, video))
    }

    LaunchedEffect(Unit) {
        Presence.connect()
        CallSetup.ensureFullScreen(context)
        CallManager.finished.collect { r ->
            if (r != null) {
                callLog.add(0, CallItem(System.nanoTime(), r.name, r.video, r.seconds, nowTime(), r.peerUid, r.incoming, r.answered))
                CallManager.consumeFinished()
            }
        }
    }

    val viewList = viewing
    BackHandler(enabled = showSearch || showAdd || creatingStatus || showInfo) {
        showSearch = false
        showAdd = false
        creatingStatus = false
        showInfo = false
    }

    val currentId = openId
    val conv = remember(currentId, chats, groups) {
        chats.firstOrNull { it.id == currentId }
            ?.let { Conversation(FireRepo.pairId(me, it.id), it.title, false, it.id, it.code) }
            ?: groups.firstOrNull { it.id == currentId }
                ?.let { Conversation(it.id, it.name, true, null, it.code) }
    }

    when {
        activeCall != null -> CallScreen(activeCall.name, activeCall.video) { seconds ->
            callLog.add(0, CallItem(System.nanoTime(), activeCall.name, activeCall.video, seconds, nowTime()))
            call = null
        }

        creatingStatus -> StatusCreatePage(onBack = { creatingStatus = false }, onPosted = { creatingStatus = false })

        viewList != null -> StatusViewer(viewList, chats) { viewing = null }

        showSearch -> SearchPage(chats, onBack = { showSearch = false }) { showSearch = false; openId = it }

        showAdd -> AddContactPage(onBack = { showAdd = false }) { showAdd = false; openId = it }

        conv != null -> {
            val other = conv.otherUid
            val isBlocked = other != null && blocked.contains(other)
            val key = chatKey(conv)
            if (ContactPrefs.isLocked(key) && unlockedId != key) {
                ChatLockGate(conv.title, onUnlocked = { unlockedId = key }, onCancel = { openId = null })
            } else if (showInfo && !conv.isGroup) {
                ContactScreen(
                    conv = conv,
                    blocked = isBlocked,
                    onBack = { showInfo = false },
                    onCall = { video -> startCall(conv.otherUid, ContactPrefs.nickname(key) ?: conv.title, video) },
                    onToggleBlock = { if (other != null) FireRepo.setBlocked(other, !isBlocked) }
                )
            } else if (showInfo && conv.isGroup) {
                GroupInfoScreen(
                    conv = conv,
                    onBack = { showInfo = false },
                    onAddMembers = { membersFor = conv.id },
                    onLeave = {
                        scope.launch {
                            try {
                                FireRepo.leaveGroup(conv.id)
                                showInfo = false
                                openId = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast("Qrupdan çıxmaq alınmadı")
                            }
                        }
                    }
                )
            } else {
                ChatScreen(
                    conv = conv,
                    blocked = isBlocked,
                    onBack = { openId = null; unlockedId = null },
                    onCall = { video -> startCall(conv.otherUid, ContactPrefs.nickname(key) ?: conv.title, video) },
                    onToggleBlock = { if (other != null) FireRepo.setBlocked(other, !isBlocked) },
                    onAddMembers = { membersFor = conv.id },
                    onLeaveGroup = {
                        scope.launch {
                            try {
                                FireRepo.leaveGroup(conv.id)
                                openId = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast("Qrupdan çıxmaq alınmadı")
                            }
                        }
                    },
                    onOpenInfo = { showInfo = true }
                )
            }
        }

        showSettings -> SettingsScreen(onBack = { showSettings = false }, onLogout = onLogout)

        else -> {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(HomeTab.entries[tabIndex].label) },
                        actions = {
                            IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, null) }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar {
                        HomeTab.entries.forEachIndexed { i, t ->
                            NavigationBarItem(
                                selected = tabIndex == i,
                                onClick = { tabIndex = i },
                                icon = { Icon(t.icon, null) },
                                label = { Text(t.label) }
                            )
                        }
                    }
                },
                floatingActionButton = {
                    if (tabIndex <= 1) {
                        FloatingActionButton(
                            onClick = { if (tabIndex == 0) showAdd = true else dialog = DialogType.GROUP_MENU },
                            containerColor = Orange,
                            contentColor = Color.Black
                        ) { Icon(Icons.Default.Add, null) }
                    }
                }
            ) { padding ->
                when (HomeTab.entries[tabIndex]) {
                    HomeTab.CHATS -> ChatsTabV2(chats, blocked, padding, onOpen = { openId = it }, onSearch = { showSearch = true })
                    HomeTab.STATUS -> StatusTab(padding, chats, onCreate = { creatingStatus = true }, onView = { viewing = it })
                    HomeTab.GROUPS -> GroupsTab(groups, padding) { openId = it }
                    HomeTab.CALLS -> CallsTab(callLog, padding) { item -> startCall(item.peerUid, item.name, item.video) }                    HomeTab.PROFILE -> ProfileScreen(modifier = Modifier.padding(padding))
                }
            }

            when (dialog) {
                DialogType.ADD_CONTACT -> InputDialog(
                    title = "Kontakt əlavə et",
                    label = "5 simvollu kod",
                    maxLen = 5,
                    minLen = 5,
                    upper = true,
                    confirmText = "Əlavə et",
                    onDismiss = { dialog = null }
                ) { code ->
                    if (!CodeRegex.matches(code)) {
                        toast("Kod yanlışdır")
                    } else {
                        scope.launch {
                            try {
                                when (FireRepo.addContact(code)) {
                                    is AddResult.Ok -> dialog = null
                                    AddResult.NotFound -> toast("Kod tapılmadı")
                                    AddResult.Self -> toast("Bu sənin kodundur")
                                    AddResult.Exists -> toast("Artıq əlavə olunub")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                toast("Server ilə əlaqə yoxdur")
                            }
                        }
                    }
                }

                DialogType.GROUP_MENU -> AlertDialog(
                    onDismissRequest = { dialog = null },
                    title = { Text("Qrup") },
                    confirmButton = { TextButton(onClick = { dialog = DialogType.CREATE_GROUP }) { Text("Qrup yarat") } },
                    dismissButton = { TextButton(onClick = { dialog = DialogType.JOIN_GROUP }) { Text("Kodla qoşul") } }
                )

                DialogType.CREATE_GROUP -> InputDialog(
                    title = "Qrup yarat",
                    label = "Qrup adı",
                    maxLen = 40,
                    minLen = 1,
                    upper = false,
                    confirmText = "Yarat",
                    onDismiss = { dialog = null }
                ) { name ->
                    scope.launch {
                        try {
                            FireRepo.createGroup(name)
                            dialog = null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast("Qrup yaradılmadı")
                        }
                    }
                }

                DialogType.JOIN_GROUP -> InputDialog(
                    title = "Qrupa qoşul",
                    label = "Qrup kodu",
                    maxLen = 5,
                    minLen = 5,
                    upper = true,
                    confirmText = "Qoşul",
                    onDismiss = { dialog = null }
                ) { code ->
                    scope.launch {
                        try {
                            if (FireRepo.joinGroup(code)) dialog = null else toast("Qrup tapılmadı")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            toast("Qoşulmaq alınmadı")
                        }
                    }
                }

                null -> Unit
            }
        }
    }

    val gid = membersFor
    if (gid != null && conv != null) {
        AddMembersDialog(
            gid = gid,
            contacts = chats,
            onDismiss = { membersFor = null },
            onDone = { picked ->
                membersFor = null
                scope.launch {
                    try {
                        FireRepo.addMembers(gid, picked)
                        toast("Üzvlər əlavə olundu")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        toast("Üzv əlavə etmək alınmadı")
                    }
                }
            }
        )
    }
}

@Composable
private fun ChatsTab(
    chats: List<ChatItem>,
    blocked: Set<String>,
    padding: PaddingValues,
    onOpen: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = chats.filter { it.title.contains(query, ignoreCase = true) }.sortedBy { it.title.lowercase() }
    Column(Modifier.padding(padding).fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Axtar") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (shown.isEmpty()) {
            EmptyState(
                if (chats.isEmpty()) "Hələ çat yoxdur. Kodla kontakt əlavə etmək üçün + düyməsinə bas."
                else "Nəticə tapılmadı"
            )
        } else {
            LazyColumn {
                items(shown, key = { it.id }) { c ->
                    ListItem(
                        headlineContent = { Text(c.title) },
                        supportingContent = if (c.id in blocked) ({ Text("Bloklanıb") }) else null,
                        leadingContent = { Avatar(c.title) },
                        modifier = Modifier.clickable { onOpen(c.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupsTab(groups: List<GroupItem>, padding: PaddingValues, onOpen: (String) -> Unit) {
    Column(Modifier.padding(padding).fillMaxSize()) {
        if (groups.isEmpty()) {
            EmptyState("Hələ qrup yoxdur. Qrup yaratmaq və ya kodla qoşulmaq üçün + düyməsinə bas.")
        } else {
            LazyColumn {
                items(groups.sortedBy { it.name.lowercase() }, key = { it.id }) { g ->
                    ListItem(
                        headlineContent = { Text(g.name) },
                        supportingContent = { Text("Kod: ${g.code}") },
                        leadingContent = { Avatar(g.name) },
                        modifier = Modifier.clickable { onOpen(g.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallsTab(
    calls: List<CallItem>,
    padding: PaddingValues,
    onRedial: (CallItem) -> Unit
) {
    Column(Modifier.padding(padding).fillMaxSize()) {
        if (calls.isEmpty()) {
            EmptyState("Zəng tarixçəsi boşdur")
        } else {
            LazyColumn {
                items(calls, key = { it.id }) { c ->
                    ListItem(
                        headlineContent = { Text(c.name) },
                        supportingContent = {
                            Text("${if (c.video) "Video" else "Səsli"} • ${if (c.incoming) (if (c.answered) "Gələn" else "Buraxılmış") else "Çıxan"} • ${formatDuration(c.seconds * 1000)} • ${c.time}")
                        },
                        leadingContent = { Avatar(c.name) },
                        trailingContent = {
                            Icon(if (c.video) Icons.Default.Videocam else Icons.Default.Call, null, tint = Orange)
                        },
                        modifier = Modifier.clickable { onRedial(c) }                    )
                }
            }
        }
    }
}

@Composable
private fun Avatar(title: String) {
    Box(Modifier.size(44.dp).background(AccentBrush, CircleShape), contentAlignment = Alignment.Center) {
        Text(
            text = title.trim().firstOrNull()?.uppercase() ?: "?",
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun InputDialog(
    title: String,
    label: String,
    maxLen: Int,
    minLen: Int,
    upper: Boolean,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= maxLen) text = if (upper) it.uppercase() else it },
                label = { Text(label) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.trim().length >= minLen) {
                Text(confirmText)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}

@Composable
private fun AddMembersDialog(
    gid: String,
    contacts: List<ChatItem>,
    onDismiss: () -> Unit,
    onDone: (List<String>) -> Unit
) {
    var existing by remember { mutableStateOf<Set<String>?>(null) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(gid) {
        existing = try {
            FireRepo.members(gid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }
    }
    val members = existing
    val candidates = if (members == null) emptyList() else contacts.filter { it.id !in members }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Üzv əlavə et") },
        text = {
            when {
                members == null -> CircularProgressIndicator(color = Orange)
                candidates.isEmpty() -> Text("Əlavə ediləcək kontakt yoxdur")
                else -> LazyColumn {
                    items(candidates, key = { it.id }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                picked = if (c.id in picked) picked - c.id else picked + c.id
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = c.id in picked,
                                onCheckedChange = { picked = if (it) picked + c.id else picked - c.id }
                            )
                            Text(c.title)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(picked.toList()) }, enabled = picked.isNotEmpty()) { Text("Əlavə et") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Ləğv et") } }
    )
}
