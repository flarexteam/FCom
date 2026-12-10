package az.flare.fcom.data

import az.flare.fcom.profile.Profile
import az.flare.fcom.profile.generateProfileCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf

object FireRepo {
    private val db: FirebaseDatabase get() = FirebaseDatabase.getInstance()
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    val uid: String get() = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()

    fun pairId(a: String, b: String): String = listOf(a, b).sorted().joinToString("_")

    private fun msgPath(conv: Conversation) =
        if (conv.isGroup) "groups/${conv.id}/messages" else "chats/${conv.id}/messages"

    suspend fun claimCode(preferred: String): String {
        val me = uid
        val existing = db.getReference("users/$me/code").get().awaitTask().getValue(String::class.java)
        if (existing != null) return existing
        var code = preferred
        repeat(20) {
            try {
                db.getReference("codes/$code").setValue(me).awaitTask()
                db.getReference("users/$me/code").setValue(code).awaitTask()
                return code
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                code = generateProfileCode()
            }
        }
        throw IllegalStateException("Kod ayrıla bilmədi")
    }

    fun pushProfile(p: Profile) {
        val me = uid
        if (me.isEmpty()) return
        db.getReference("users/$me/p").setValue(
            mapOf(
                "name" to p.name,
                "bio" to p.bio,
                "instagram" to p.instagram,
                "telegram" to p.telegram,
                "website" to p.website,
                "code" to p.code
            )
        )
    }

    fun saveToken(token: String) {
        val me = uid
        if (me.isNotEmpty()) db.getReference("users/$me/fcm").setValue(token)
    }

    suspend fun addContact(code: String): AddResult {
        val me = uid
        val other = db.getReference("codes/$code").get().awaitTask().getValue(String::class.java)
            ?: return AddResult.NotFound
        if (other == me) return AddResult.Self
        val ref = db.getReference("users/$me/contacts/$other")
        if (ref.get().awaitTask().exists()) return AddResult.Exists
        ref.setValue(true).awaitTask()
        return AddResult.Ok(other)
    }

    fun contactsFlow(): Flow<List<ChatItem>> =
        keyedFlow("users/$uid/contacts", { "users/$it/p" }) { key, d ->
            val code = d.child("code").getValue(String::class.java).orEmpty()
            val name = d.child("name").getValue(String::class.java).orEmpty()
            ChatItem(key, name.ifBlank { code.ifBlank { "?" } }, code)
        }.catch { emit(emptyList()) }

    fun blockedFlow(): Flow<Set<String>> =
        listen("users/$uid/blocked") { s -> s.children.mapNotNull { it.key }.toSet() }
            .catch { emit(emptySet()) }

    fun setBlocked(other: String, on: Boolean) {
        val ref = db.getReference("users/$uid/blocked/$other")
        if (on) ref.setValue(true) else ref.removeValue()
    }

    suspend fun report(targetId: String, isGroup: Boolean, reason: String) {
        db.getReference("reports").push().setValue(
            mapOf(
                "from" to uid,
                "target" to targetId,
                "group" to isGroup,
                "reason" to reason,
                "ts" to ServerValue.TIMESTAMP
            )
        ).awaitTask()
    }

    suspend fun createGroup(name: String): GroupItem {
        val me = uid
        val gid = db.getReference("groups").push().key ?: throw IllegalStateException("Qrup yaradıla bilmədi")
        var code = generateProfileCode()
        var claimed = false
        var tries = 0
        while (!claimed && tries < 20) {
            try {
                db.getReference("groupCodes/$code").setValue(gid).awaitTask()
                claimed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                code = generateProfileCode()
                tries++
            }
        }
        if (!claimed) throw IllegalStateException("Kod ayrıla bilmədi")
        db.getReference("groups/$gid").setValue(
            mapOf(
                "meta" to mapOf("name" to name, "code" to code, "owner" to me),
                "members" to mapOf(me to true)
            )
        ).awaitTask()
        db.getReference("users/$me/groups/$gid").setValue(true).awaitTask()
        return GroupItem(gid, name, code)
    }

    suspend fun joinGroup(code: String): Boolean {
        val me = uid
        val gid = db.getReference("groupCodes/$code").get().awaitTask().getValue(String::class.java)
            ?: return false
        db.getReference("groups/$gid/members/$me").setValue(true).awaitTask()
        db.getReference("users/$me/groups/$gid").setValue(true).awaitTask()
        return true
    }

    fun groupsFlow(): Flow<List<GroupItem>> =
        keyedFlow("users/$uid/groups", { "groups/$it/meta" }) { key, d ->
            GroupItem(
                key,
                d.child("name").getValue(String::class.java).orEmpty(),
                d.child("code").getValue(String::class.java).orEmpty()
            )
        }.catch { emit(emptyList()) }

    suspend fun members(gid: String): Set<String> =
        db.getReference("groups/$gid/members").get().awaitTask().children.mapNotNull { it.key }.toSet()

    suspend fun addMembers(gid: String, uids: Collection<String>) {
        val updates = hashMapOf<String, Any?>()
        uids.forEach {
            updates["groups/$gid/members/$it"] = true
            updates["users/$it/groups/$gid"] = true
        }
        db.reference.updateChildren(updates).awaitTask()
    }

    suspend fun leaveGroup(gid: String) {
        val me = uid
        db.reference.updateChildren(
            hashMapOf<String, Any?>("groups/$gid/members/$me" to null, "users/$me/groups/$gid" to null)
        ).awaitTask()
    }

    fun messagesFlow(conv: Conversation): Flow<List<Message>> = callbackFlow<List<Message>> {
        val me = uid
        val raw = linkedMapOf<String, Message>()
        var cleared = 0L

        fun emit() {
            trySend(raw.values.filter { it.ts > cleared }.sortedWith(compareBy({ it.ts }, { it.id })))
        }

        val clearedRef = db.getReference("users/$me/cleared/${conv.id}")
        val clearedListener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                cleared = s.getValue(Long::class.java) ?: 0L
                emit()
            }

            override fun onCancelled(e: DatabaseError) {}
        }
        val query = db.getReference(msgPath(conv)).orderByKey().limitToLast(300)
        val childListener = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previous: String?) {
                parse(s, me)?.let {
                    raw[it.id] = it
                    emit()
                }
            }

            override fun onChildChanged(s: DataSnapshot, previous: String?) {
                parse(s, me)?.let {
                    raw[it.id] = it
                    emit()
                }
            }

            override fun onChildRemoved(s: DataSnapshot) {
                s.key?.let {
                    raw.remove(it)
                    emit()
                }
            }

            override fun onChildMoved(s: DataSnapshot, previous: String?) {}

            override fun onCancelled(e: DatabaseError) {
                close(e.toException())
            }
        }
        clearedRef.addValueEventListener(clearedListener)
        query.addChildEventListener(childListener)
        awaitClose {
            clearedRef.removeEventListener(clearedListener)
            query.removeEventListener(childListener)
        }
    }.catch { emit(emptyList()) }

    private fun parse(s: DataSnapshot, me: String): Message? {
        val key = s.key ?: return null
        val sender = s.child("s").getValue(String::class.java) ?: return null
        val ts = s.child("ts").getValue(Long::class.java) ?: 0L
        val kind = runCatching { MsgKind.valueOf(s.child("k").getValue(String::class.java).orEmpty()) }
            .getOrDefault(MsgKind.TEXT)
        val status = when (s.child("st").getValue(String::class.java)) {
            "r" -> MsgStatus.READ
            "d" -> MsgStatus.DELIVERED
            else -> MsgStatus.SENT
        }
        return Message(
            id = key,
            kind = kind,
            mine = sender == me,
            time = timeFormat.format(Date(ts)),
            ts = ts,
            senderName = s.child("sn").getValue(String::class.java).orEmpty(),
            text = s.child("t").getValue(String::class.java).orEmpty(),
            url = s.child("u").getValue(String::class.java).orEmpty(),
            durationMs = s.child("d").getValue(Long::class.java) ?: 0L,
            sizeBytes = s.child("z").getValue(Long::class.java) ?: 0L,
            status = status,
            replyTo = s.child("rp").getValue(String::class.java).orEmpty(),
            reactions = s.child("r").children.mapNotNull { r ->
                val k = r.key
                val v = r.getValue(String::class.java)
                if (k != null && v != null) k to v else null
            }.toMap()
        )
    }

    suspend fun send(
        conv: Conversation,
        kind: MsgKind,
        text: String,
        url: String,
        durationMs: Long,
        sizeBytes: Long,
        senderName: String
    ) {
        val me = uid
        val data = hashMapOf<String, Any>(
            "s" to me,
            "k" to kind.name,
            "ts" to ServerValue.TIMESTAMP,
            "st" to "s",
            "sn" to senderName
        )
        if (text.isNotEmpty()) data["t"] = text
        if (url.isNotEmpty()) data["u"] = url
        if (durationMs > 0) data["d"] = durationMs
        if (sizeBytes > 0) data["z"] = sizeBytes
        db.getReference(msgPath(conv)).push().setValue(data).awaitTask()
        conv.otherUid?.let { db.getReference("users/$it/contacts/$me").setValue(true) }
        val preview = when (kind) {
            MsgKind.TEXT -> text
            MsgKind.GIF -> "GIF"
            MsgKind.VOICE -> "Səsli mesaj"
            MsgKind.FILE -> text
        }
        try {
            ServerApi.notify(conv, preview)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
        }
    }

    fun markRead(conv: Conversation, messages: List<Message>) {
        if (conv.isGroup) return
        val unread = messages.filter { !it.mine && it.status != MsgStatus.READ }
        if (unread.isEmpty()) return
        db.getReference(msgPath(conv)).updateChildren(unread.associate { "${it.id}/st" to "r" })
    }

    fun setTyping(conv: Conversation, typing: Boolean) {
        if (conv.isGroup) return
        val ref = db.getReference("chats/${conv.id}/typing/$uid")
        if (typing) {
            ref.onDisconnect().removeValue()
            ref.setValue(true)
        } else {
            ref.removeValue()
        }
    }

    fun typingFlow(conv: Conversation): Flow<Boolean> {
        if (conv.isGroup) return flowOf(false)
        val me = uid
        return listen("chats/${conv.id}/typing") { s ->
            s.children.any { it.key != me && it.getValue(Boolean::class.java) == true }
        }.catch { emit(false) }
    }

    fun clearChat(conv: Conversation, lastTs: Long) {
        db.getReference("users/$uid/cleared/${conv.id}").setValue(lastTs)
    }

    private fun <T> listen(path: String, map: (DataSnapshot) -> T): Flow<T> = callbackFlow {
        val ref = db.getReference(path)
        val listener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                trySend(map(s))
            }

            override fun onCancelled(e: DatabaseError) {
                close(e.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun <T> keyedFlow(
        listPath: String,
        itemPath: (String) -> String,
        build: (String, DataSnapshot) -> T
    ): Flow<List<T>> = callbackFlow {
        val items = linkedMapOf<String, T>()
        val listeners = mutableMapOf<String, Pair<DatabaseReference, ValueEventListener>>()
        val listRef = db.getReference(listPath)
        val listListener = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val keys = s.children.mapNotNull { it.key }.toSet()
                (listeners.keys - keys).toList().forEach { k ->
                    listeners.remove(k)?.let { (r, l) -> r.removeEventListener(l) }
                    items.remove(k)
                }
                keys.filter { it !in listeners }.forEach { k ->
                    val r = db.getReference(itemPath(k))
                    val l = object : ValueEventListener {
                        override fun onDataChange(d: DataSnapshot) {
                            items[k] = build(k, d)
                            trySend(items.values.toList())
                        }

                        override fun onCancelled(e: DatabaseError) {}
                    }
                    listeners[k] = r to l
                    r.addValueEventListener(l)
                }
                trySend(items.values.toList())
            }

            override fun onCancelled(e: DatabaseError) {
                close(e.toException())
            }
        }
        listRef.addValueEventListener(listListener)
        awaitClose {
            listRef.removeEventListener(listListener)
            listeners.values.forEach { (r, l) -> r.removeEventListener(l) }
        }
    }
}
