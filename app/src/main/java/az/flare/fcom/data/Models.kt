package az.flare.fcom.data

import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

enum class MsgStatus { SENT, DELIVERED, READ }

enum class MsgKind { TEXT, GIF, VOICE, FILE }

data class Message(
    val id: String,
    val kind: MsgKind,
    val mine: Boolean,
    val time: String,
    val ts: Long,
    val senderName: String,
    val text: String = "",
    val url: String = "",
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
    val status: MsgStatus = MsgStatus.SENT,
    val replyTo: String = "",
    val reactions: Map<String, String> = emptyMap()
)

data class ChatItem(val id: String, val title: String, val code: String)

data class GroupItem(val id: String, val name: String, val code: String)

data class Conversation(
    val id: String,
    val title: String,
    val isGroup: Boolean,
    val otherUid: String?,
    val code: String
)

sealed interface AddResult {
    data class Ok(val uid: String) : AddResult
    data object NotFound : AddResult
    data object Self : AddResult
    data object Exists : AddResult
}

internal suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
}
