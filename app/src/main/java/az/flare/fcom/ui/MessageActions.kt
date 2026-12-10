package az.flare.fcom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import az.flare.fcom.data.ContactPrefs
import az.flare.fcom.data.Conversation
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.Message
import az.flare.fcom.data.MsgKind

internal val ReactionEmojis = listOf(
    "\uD83D\uDC4D", "\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDE4F"
)

internal fun previewOf(m: Message): String = when (m.kind) {
    MsgKind.TEXT -> m.text
    MsgKind.GIF -> "GIF"
    MsgKind.VOICE -> "Səsli mesaj"
    MsgKind.FILE -> m.text
}

@Composable
internal fun ReactionsRow(m: Message) {
    if (m.reactions.isEmpty()) return
    val grouped = m.reactions.values.groupingBy { it }.eachCount()
    Row(
        Modifier.padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        grouped.forEach { (emoji, count) ->
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(
                    if (count > 1) "$emoji $count" else emoji,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
internal fun ReplyQuote(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.widthIn(max = 290.dp).padding(bottom = 2.dp)
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(Orange))
            Text(
                text,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
internal fun ReplyBar(text: String, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(28.dp).background(Orange))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("Cavab", fontSize = 11.sp, color = Orange)
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
        }
        IconButton(onClick = onCancel) { Icon(Icons.Default.Close, null) }
    }
}

@Composable
internal fun MessageActionDialog(
    m: Message,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val mine = remember(m.id) { m.reactions[FireRepo.uid] }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ReactionEmojis.forEach { e ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(if (mine == e) Orange.copy(alpha = 0.3f) else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { onReact(e) },
                            contentAlignment = Alignment.Center
                        ) { Text(e, fontSize = 22.sp) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ActionRow("Cavab ver", onReply)
                if (m.kind == MsgKind.TEXT) ActionRow("Kopyala", onCopy)
                ActionRow("Yönləndir", onForward)
                if (m.mine) ActionRow("Sil", onDelete, MaterialTheme.colorScheme.error)
            }
        }
    )
}

@Composable
private fun ActionRow(label: String, onClick: () -> Unit, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Text(
        label,
        color = color,
        fontSize = 16.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp)
    )
}

@Composable
internal fun ForwardDialog(onDismiss: () -> Unit, onPick: (Conversation) -> Unit) {
    ContactPrefs.init(LocalContext.current)
    val me = remember { FireRepo.uid }
    val chats by remember { FireRepo.contactsFlow() }.collectAsState(initial = emptyList())
    val groups by remember { FireRepo.groupsFlow() }.collectAsState(initial = emptyList())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Yönləndir") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(chats, key = { "c" + it.id }) { c ->
                    val name = ContactPrefs.nickname(c.id) ?: c.title
                    ListItem(
                        headlineContent = { Text(name) },
                        leadingContent = { AvatarCircle(name, 36.dp) },
                        modifier = Modifier.clickable {
                            onPick(Conversation(FireRepo.pairId(me, c.id), c.title, false, c.id, c.code))
                        }
                    )
                }
                items(groups, key = { "g" + it.id }) { g ->
                    ListItem(
                        headlineContent = { Text(g.name) },
                        leadingContent = { AvatarCircle(g.name, 36.dp) },
                        modifier = Modifier.clickable { onPick(Conversation(g.id, g.name, true, null, g.code)) }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Bağla") } }
    )
}
