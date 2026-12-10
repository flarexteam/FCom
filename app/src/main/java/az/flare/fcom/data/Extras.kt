package az.flare.fcom.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

private val db get() = FirebaseDatabase.getInstance()

fun chatKey(conv: Conversation): String = conv.otherUid ?: conv.id

object ContactPrefs {
    private var prefs: SharedPreferences? = null
    private val tick = mutableIntStateOf(0)

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("contact_prefs", Context.MODE_PRIVATE)
    }

    private fun p(): SharedPreferences = prefs ?: error("ContactPrefs.init çağırılmayıb")

    private fun items(key: String): Set<String> {
        tick.intValue
        return p().getStringSet(key, emptySet()) ?: emptySet()
    }

    private fun mark(key: String, id: String, on: Boolean) {
        val s = items(key).toMutableSet()
        if (on) s.add(id) else s.remove(id)
        p().edit().putStringSet(key, s).apply()
        tick.intValue++
    }

    fun isFavorite(id: String) = id in items("fav")
    fun setFavorite(id: String, on: Boolean) = mark("fav", id, on)
    fun isMuted(id: String) = id in items("mute")
    fun setMuted(id: String, on: Boolean) = mark("mute", id, on)
    fun isLocked(id: String) = id in items("lock")
    fun setLocked(id: String, on: Boolean) = mark("lock", id, on)

    fun nickname(uid: String): String? {
        tick.intValue
        return p().getString("nick_$uid", null)?.takeIf { it.isNotBlank() }
    }

    fun setNickname(uid: String, name: String) {
        p().edit().putString("nick_$uid", name.trim()).apply()
        tick.intValue++
    }

    private fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun hasPin(): Boolean = p().getString("pin_hash", null) != null

    fun setPin(pin: String) {
        val salt = java.util.UUID.randomUUID().toString()
        p().edit().putString("pin_salt", salt).putString("pin_hash", hash(pin, salt)).apply()
    }

    fun checkPin(pin: String): Boolean {
        val salt = p().getString("pin_salt", null) ?: return false
        return p().getString("pin_hash", null) == hash(pin, salt)
    }

    fun clearPin() {
        p().edit().remove("pin_salt").remove("pin_hash").apply()
    }
}

data class ChatMeta(
    val text: String = "",
    val ts: Long = 0L,
    val mine: Boolean = false,
    val status: MsgStatus = MsgStatus.SENT,
    val unread: Int = 0
)

fun formatListTime(ts: Long): String {
    if (ts <= 0) return ""
    val now = System.currentTimeMillis()
    val day = 24L * 3600 * 1000
    val offset = java.util.TimeZone.getDefault().getOffset(now).toLong()
    val dayDiff = (now + offset) / day - (ts + offset) / day
    return when {
        dayDiff <= 0 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
        dayDiff == 1L -> "Dünən"
        else -> SimpleDateFormat("dd.MM.yy", Locale.getDefault()).format(Date(ts))
    }
}

object MetaRepo {
    fun flow(conv: Conversation): Flow<ChatMeta> = callbackFlow {
        val me = FireRepo.uid
        val path = if (conv.isGroup) "groups/${conv.id}/messages" else "chats/${conv.id}/messages"
        val query = db.getReference(path).orderByKey().limitToLast(50)
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val list = s.children.toList()
                val last = list.lastOrNull()
                if (last == null) {
                    trySend(ChatMeta())
                    return
                }
                val kind = last.child("k").getValue(String::class.java)
                val text = when (kind) {
                    "GIF" -> "GIF"
                    "VOICE" -> "Səsli mesaj"
                    else -> last.child("t").getValue(String::class.java).orEmpty()
                }
                val st = when (last.child("st").getValue(String::class.java)) {
                    "r" -> MsgStatus.READ
                    "d" -> MsgStatus.DELIVERED
                    else -> MsgStatus.SENT
                }
                val unread = if (conv.isGroup) 0 else list.count {
                    it.child("s").getValue(String::class.java) != me && it.child("st").getValue(String::class.java) != "r"
                }
                trySend(
                    ChatMeta(
                        text = text,
                        ts = last.child("ts").getValue(Long::class.java) ?: 0L,
                        mine = last.child("s").getValue(String::class.java) == me,
                        status = st,
                        unread = unread
                    )
                )
            }

            override fun onCancelled(e: DatabaseError) {
                close()
            }
        }
        query.addValueEventListener(listener)
        awaitClose { query.removeEventListener(listener) }
    }
}

object Presence {
    private var started = false
    private val fmt get() = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())

    fun connect() {
        val me = FirebaseAuth.getInstance().currentUser?.uid ?: return
        if (started) return
        started = true
        val ref = db.getReference("users/$me/presence")
        db.getReference(".info/connected").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (s.getValue(Boolean::class.java) == true) {
                    ref.onDisconnect().setValue(mapOf("on" to false, "ts" to ServerValue.TIMESTAMP))
                    ref.setValue(mapOf("on" to true, "ts" to ServerValue.TIMESTAMP))
                }
            }

            override fun onCancelled(e: DatabaseError) {}
        })
    }

    fun flow(uid: String): Flow<String> = callbackFlow {
        val ref = db.getReference("users/$uid/presence")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val on = s.child("on").getValue(Boolean::class.java) == true
                val ts = s.child("ts").getValue(Long::class.java) ?: 0L
                trySend(
                    when {
                        on -> "onlayn"
                        ts > 0 -> "son görülmə ${fmt.format(Date(ts))}"
                        else -> ""
                    }
                )
            }

            override fun onCancelled(e: DatabaseError) {
                close()
            }
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }
}

object Directory {
    suspend fun nameOf(uid: String): String {
        val s = db.getReference("users/$uid/p").get().awaitTask()
        return s.child("name").getValue(String::class.java)?.takeIf { it.isNotBlank() }
            ?: s.child("code").getValue(String::class.java).orEmpty()
    }

    suspend fun profile(uid: String): Map<String, String> {
        val s = db.getReference("users/$uid/p").get().awaitTask()
        return listOf("name", "bio", "instagram", "telegram", "website", "code").associateWith {
            s.child(it).getValue(String::class.java).orEmpty()
        }
    }
}

object MessageOps {
    private fun path(conv: Conversation) =
        if (conv.isGroup) "groups/${conv.id}/messages" else "chats/${conv.id}/messages"

    suspend fun delete(conv: Conversation, id: String) {
        db.getReference("${path(conv)}/$id").removeValue().awaitTask()
    }

    suspend fun react(conv: Conversation, id: String, emoji: String, current: String?) {
        val ref = db.getReference("${path(conv)}/$id/r/${FireRepo.uid}")
        if (current == emoji) ref.removeValue().awaitTask() else ref.setValue(emoji).awaitTask()
    }

    suspend fun sendReply(conv: Conversation, text: String, quoted: String, senderName: String) {
        val me = FireRepo.uid
        val data = hashMapOf<String, Any>(
            "s" to me,
            "k" to "TEXT",
            "ts" to ServerValue.TIMESTAMP,
            "st" to "s",
            "sn" to senderName,
            "t" to text,
            "rp" to quoted.take(120)
        )
        db.getReference(path(conv)).push().setValue(data).awaitTask()
        conv.otherUid?.let { db.getReference("users/$it/contacts/$me").setValue(true) }
        try {
            ServerApi.notify(conv, text)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
        }
    }
}

data class GroupMeta(val name: String = "", val code: String = "", val owner: String = "", val photo: String = "")

object GroupOps {
    fun metaFlow(gid: String): Flow<GroupMeta> = callbackFlow {
        val ref = db.getReference("groups/$gid/meta")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(
                    GroupMeta(
                        s.child("name").getValue(String::class.java).orEmpty(),
                        s.child("code").getValue(String::class.java).orEmpty(),
                        s.child("owner").getValue(String::class.java).orEmpty(),
                        s.child("photo").getValue(String::class.java).orEmpty()
                    )
                )
            }

            override fun onCancelled(e: DatabaseError) {
                close()
            }
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    fun membersFlow(gid: String): Flow<List<String>> = callbackFlow {
        val ref = db.getReference("groups/$gid/members")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(s.children.mapNotNull { it.key })
            }

            override fun onCancelled(e: DatabaseError) {
                close()
            }
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    suspend fun rename(gid: String, name: String) {
        db.getReference("groups/$gid/meta/name").setValue(name.trim().take(40)).awaitTask()
    }

    suspend fun setPhoto(gid: String, fileId: String) {
        db.getReference("groups/$gid/meta/photo").setValue(fileId).awaitTask()
    }

    suspend fun removeMember(gid: String, uid: String) {
        db.getReference("groups/$gid/members/$uid").removeValue().awaitTask()
        db.getReference("users/$uid/groups/$gid").removeValue().awaitTask()
    }
}

data class StatusItem(
    val id: String,
    val owner: String,
    val kind: String,
    val text: String,
    val url: String,
    val cat: String,
    val ts: Long,
    val exp: Long,
    val likes: Int,
    val liked: Boolean,
    val views: Int,
    val seen: Boolean
)

object StatusRepo {
    const val DAILY = "DAILY"
    const val AD = "AD"

    fun flow(): Flow<List<StatusItem>> = callbackFlow {
        val me = FireRepo.uid
        val ref = db.getReference("statuses")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val now = System.currentTimeMillis()
                val out = mutableListOf<StatusItem>()
                s.children.forEach { owner ->
                    owner.children.forEach { it ->
                        val exp = it.child("exp").getValue(Long::class.java) ?: 0L
                        if (exp > now) {
                            out.add(
                                StatusItem(
                                    id = it.key.orEmpty(),
                                    owner = owner.key.orEmpty(),
                                    kind = it.child("k").getValue(String::class.java).orEmpty(),
                                    text = it.child("t").getValue(String::class.java).orEmpty(),
                                    url = it.child("u").getValue(String::class.java).orEmpty(),
                                    cat = it.child("cat").getValue(String::class.java) ?: DAILY,
                                    ts = it.child("ts").getValue(Long::class.java) ?: 0L,
                                    exp = exp,
                                    likes = it.child("likes").childrenCount.toInt(),
                                    liked = it.child("likes/$me").exists(),
                                    views = it.child("views").childrenCount.toInt(),
                                    seen = it.child("views/$me").exists()
                                )
                            )
                        }
                    }
                }
                trySend(out.sortedBy { it.ts })
            }

            override fun onCancelled(e: DatabaseError) {
                close()
            }
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }

    suspend fun post(kind: String, text: String, url: String, cat: String, hours: Int) {
        val me = FireRepo.uid
        val ref = db.getReference("statuses/$me").push()
        val map = hashMapOf<String, Any>(
            "k" to kind,
            "cat" to cat,
            "ts" to ServerValue.TIMESTAMP,
            "exp" to System.currentTimeMillis() + hours * 3600_000L
        )
        if (text.isNotEmpty()) map["t"] = text
        if (url.isNotEmpty()) map["u"] = url
        ref.setValue(map).awaitTask()
    }

    fun delete(item: StatusItem) {
        db.getReference("statuses/${item.owner}/${item.id}").removeValue()
    }

    fun toggleLike(item: StatusItem) {
        val ref = db.getReference("statuses/${item.owner}/${item.id}/likes/${FireRepo.uid}")
        if (item.liked) ref.removeValue() else ref.setValue(true)
    }

    fun markSeen(item: StatusItem) {
        if (!item.seen) db.getReference("statuses/${item.owner}/${item.id}/views/${FireRepo.uid}").setValue(true)
    }
}
