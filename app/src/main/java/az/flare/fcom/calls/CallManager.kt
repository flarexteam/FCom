package az.flare.fcom.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import az.flare.fcom.data.CallApi
import az.flare.fcom.data.FireRepo
import az.flare.fcom.data.Notifier
import az.flare.fcom.profile.ProfileStore
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

enum class CallPhase { IDLE, OUTGOING, INCOMING, CONNECTING, CONNECTED, ENDED }

data class CallState(
    val phase: CallPhase = CallPhase.IDLE,
    val callId: String = "",
    val peerName: String = "",
    val video: Boolean = false,
    val muted: Boolean = false,
    val speaker: Boolean = false,
    val cameraOn: Boolean = false,
    val front: Boolean = true,
    val connectedAt: Long = 0L,
    val note: String = ""
)

data class CallRecord(
    val peerUid: String,
    val name: String,
    val video: Boolean,
    val seconds: Long,
    val incoming: Boolean,
    val answered: Boolean,
    val stamp: Long
)

private open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(d: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(e: String?) {}
    override fun onSetFailure(e: String?) {}
}

private open class PcAdapter : PeerConnection.Observer {
    override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
    override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {}
    override fun onIceConnectionReceivingChange(b: Boolean) {}
    override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) {}
    override fun onIceCandidate(c: IceCandidate?) {}
    override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) {}
    override fun onAddStream(s: MediaStream?) {}
    override fun onRemoveStream(s: MediaStream?) {}
    override fun onDataChannel(d: DataChannel?) {}
    override fun onRenegotiationNeeded() {}
}

object CallManager {
    private const val RING_MS = 45_000L
    private const val CONNECT_MS = 30_000L

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val db get() = FirebaseDatabase.getInstance()

    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()
    private val _local = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _local.asStateFlow()
    private val _remote = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remote.asStateFlow()
    private val _finished = MutableStateFlow<CallRecord?>(null)
    val finished: StateFlow<CallRecord?> = _finished.asStateFlow()

    private var appCtx: Context? = null
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var audioTrack: AudioTrack? = null
    private var videoTrack: VideoTrack? = null
    private var videoSource: VideoSource? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var callRef: DatabaseReference? = null
    private var job: Job? = null
    private var incoming = false
    private var peerUid = ""
    private var nodeReady = false
    private var remoteSet = false
    private var answerApplied = false
    private var timeout: Runnable? = null
    private var ringback: ToneGenerator? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private val pendingOut = mutableListOf<Map<String, Any?>>()
    private val pendingIn = mutableListOf<IceCandidate>()
    private val cleanups = mutableListOf<() -> Unit>()

    val eglBaseContext: EglBase.Context get() = egl!!.eglBaseContext

    fun isBusy(): Boolean = _state.value.phase.let {
        it == CallPhase.OUTGOING || it == CallPhase.INCOMING || it == CallPhase.CONNECTING || it == CallPhase.CONNECTED
    }

    private fun update(block: (CallState) -> CallState) {
        _state.value = block(_state.value)
    }

    private fun ensureFactory(ctx: Context) {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(ctx).createInitializationOptions()
        )
        val e = EglBase.create()
        egl = e
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(e.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(e.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun resetFields() {
        nodeReady = false
        remoteSet = false
        answerApplied = false
        pendingOut.clear()
        pendingIn.clear()
        _local.value = null
        _remote.value = null
    }

    fun startOutgoing(ctx: Context, uid: String, name: String, video: Boolean) {
        if (isBusy()) return
        val app = ctx.applicationContext
        appCtx = app
        val ref = db.getReference("calls").push()
        val callId = ref.key ?: return
        resetFields()
        incoming = false
        peerUid = uid
        callRef = ref
        _state.value = CallState(
            phase = CallPhase.OUTGOING,
            callId = callId,
            peerName = name,
            video = video,
            speaker = video,
            cameraOn = video
        )
        startAudio(app)
        job = scope.launch {
            try {
                ensureFactory(app)
                val ice = CallApi.iceServers()
                createPeer(ice)
                addLocalMedia(app, video)
                val connection = pc!!
                val offer = connection.makeOffer(constraints(video))
                connection.setLocal(offer)
                val profile = ProfileStore(app).load()
                ref.setValue(
                    mapOf(
                        "caller" to FireRepo.uid,
                        "callee" to uid,
                        "video" to video,
                        "name" to profile.name.ifBlank { profile.code },
                        "ts" to ServerValue.TIMESTAMP,
                        "state" to "ringing",
                        "offer" to mapOf("sdp" to offer.description, "type" to "offer")
                    )
                ).await()
                nodeReady = true
                pendingOut.forEach { ref.child("callerCandidates").push().setValue(it) }
                pendingOut.clear()
                listenOutgoing(ref)
                val code = CallApi.signal(callId, "ring")
                when {
                    code == 404 -> end("Əlçatmazdır", true)
                    code == 403 -> end("Zəng mümkün deyil", true)
                    code !in 200..299 -> end("Zəng başlamadı", true)
                    else -> {
                        startRingback()
                        CallService.start(app)
                        arm(RING_MS) { end("Cavab verilmədi", true) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                end("Zəng başlamadı", true)
            }
        }
    }

    private fun listenOutgoing(ref: DatabaseReference) {
        listenValue(ref.child("answer")) { s ->
            if (s.exists() && !answerApplied) {
                answerApplied = true
                val sdp = s.child("sdp").getValue(String::class.java).orEmpty()
                scope.launch {
                    try {
                        pc?.setRemote(SessionDescription(SessionDescription.Type.ANSWER, sdp))
                        remoteSet = true
                        drainCandidates()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        end("Bağlantı qurulmadı", true)
                    }
                }
            }
        }
        listenChildren(ref.child("calleeCandidates")) { addRemoteCandidate(it) }
        listenValue(ref.child("state")) { s ->
            when (s.getValue(String::class.java)) {
                "accepted" -> if (_state.value.phase == CallPhase.OUTGOING) {
                    stopRingback()
                    cancelTimeout()
                    update { it.copy(phase = CallPhase.CONNECTING) }
                    arm(CONNECT_MS) { end("Bağlantı qurulmadı", true) }
                }

                "declined" -> end("Zəngdən imtina edildi", false)
                "ended" -> end("Zəng bitdi", false)
            }
        }
    }

    fun prepareIncoming(ctx: Context, callId: String, name: String, video: Boolean) {
        val current = _state.value
        if (current.callId == callId && isBusy()) return
        if (isBusy()) {
            declineById(ctx, callId)
            return
        }
        val app = ctx.applicationContext
        appCtx = app
        resetFields()
        incoming = true
        val ref = db.getReference("calls/$callId")
        callRef = ref
        _state.value = CallState(
            phase = CallPhase.INCOMING,
            callId = callId,
            peerName = name,
            video = video,
            speaker = video,
            cameraOn = video
        )
        listenValue(ref.child("state")) { s ->
            val v = s.getValue(String::class.java)
            val phase = _state.value.phase
            if (v == null || v == "ended" || v == "missed" || v == "declined") {
                end(if (phase == CallPhase.INCOMING) "Buraxılmış zəng" else "Zəng bitdi", false)
            }
        }
        ref.child("caller").get().addOnSuccessListener { peerUid = it.getValue(String::class.java).orEmpty() }
        arm(RING_MS + 5000) { end("Buraxılmış zəng", false) }
    }

    fun accept(ctx: Context, withCamera: Boolean) {
        if (_state.value.phase != CallPhase.INCOMING) return
        val app = ctx.applicationContext
        appCtx = app
        val ref = callRef ?: return
        Notifier.cancelCall(app)
        cancelTimeout()
        update { it.copy(phase = CallPhase.CONNECTING) }
        startAudio(app)
        job = scope.launch {
            try {
                ensureFactory(app)
                val snap = ref.get().await()
                val wantsVideo = snap.child("video").getValue(Boolean::class.java) == true
                val useCamera = wantsVideo && withCamera
                peerUid = snap.child("caller").getValue(String::class.java).orEmpty()
                val sdp = snap.child("offer/sdp").getValue(String::class.java) ?: throw IllegalStateException()
                update { it.copy(video = wantsVideo, cameraOn = useCamera, speaker = wantsVideo) }
                applySpeaker()
                val ice = CallApi.iceServers()
                createPeer(ice)
                addLocalMedia(app, useCamera)
                val connection = pc!!
                connection.setRemote(SessionDescription(SessionDescription.Type.OFFER, sdp))
                remoteSet = true
                val answer = connection.makeAnswer(constraints(useCamera))
                connection.setLocal(answer)
                nodeReady = true
                pendingOut.forEach { ref.child("calleeCandidates").push().setValue(it) }
                pendingOut.clear()
                ref.child("answer").setValue(mapOf("sdp" to answer.description, "type" to "answer")).await()
                ref.child("state").setValue("accepted")
                listenChildren(ref.child("callerCandidates")) { addRemoteCandidate(it) }
                CallService.start(app)
                arm(CONNECT_MS) { end("Bağlantı qurulmadı", true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                end("Bağlantı qurulmadı", true)
            }
        }
    }

    fun decline() {
        if (_state.value.phase != CallPhase.INCOMING) return
        runCatching { callRef?.child("state")?.setValue("declined") }
        appCtx?.let { Notifier.cancelCall(it) }
        end("Zəngdən imtina edildiniz", false)
    }

    fun declineById(ctx: Context, callId: String) {
        if (_state.value.callId == callId && _state.value.phase == CallPhase.INCOMING) {
            decline()
        } else if (_state.value.callId != callId) {
            db.getReference("calls/$callId/state").setValue("declined")
        }
    }

    fun remoteEnded(callId: String) {
        if (_state.value.callId == callId && _state.value.phase == CallPhase.INCOMING) {
            end("Buraxılmış zəng", false)
        }
    }

    fun hangup() {
        if (isBusy()) end("Zəng bitdi", true)
    }

    fun consumeFinished() {
        _finished.value = null
    }

    fun reset() {
        if (_state.value.phase == CallPhase.ENDED) _state.value = CallState()
    }

    fun toggleMute() {
        val m = !_state.value.muted
        audioTrack?.setEnabled(!m)
        update { it.copy(muted = m) }
    }

    fun toggleSpeaker() {
        update { it.copy(speaker = !it.speaker) }
        applySpeaker()
    }

    fun toggleCamera() {
        val on = !_state.value.cameraOn
        videoTrack?.setEnabled(on)
        update { it.copy(cameraOn = on) }
    }

    fun switchCamera() {
        capturer?.switchCamera(null)
        update { it.copy(front = !it.front) }
    }

    private fun end(note: String, notifyPeer: Boolean) {
        val s = _state.value
        if (s.phase == CallPhase.IDLE || s.phase == CallPhase.ENDED) return
        val answered = s.connectedAt > 0
        val seconds = if (answered) (SystemClock.elapsedRealtime() - s.connectedAt) / 1000 else 0L
        job?.cancel()
        job = null
        cancelTimeout()
        stopRingback()
        cleanups.forEach { runCatching { it() } }
        cleanups.clear()
        if (notifyPeer) {
            runCatching { callRef?.child("state")?.setValue("ended") }
            if (s.phase == CallPhase.OUTGOING && s.callId.isNotEmpty()) {
                scope.launch { runCatching { CallApi.signal(s.callId, "end") } }
            }
        }
        appCtx?.let {
            Notifier.cancelCall(it)
            CallService.stop(it)
            stopAudio(it)
        }
        _finished.value = CallRecord(peerUid, s.peerName, s.video, seconds, incoming, answered, System.currentTimeMillis())
        _state.value = s.copy(phase = CallPhase.ENDED, note = note)
        releaseMedia()
        resetFields()
        callRef = null
    }

    private fun releaseMedia() {
        val connection = pc
        val aTrack = audioTrack
        val vTrack = videoTrack
        val vSource = videoSource
        val cap = capturer
        val h = helper
        pc = null
        audioTrack = null
        videoTrack = null
        videoSource = null
        capturer = null
        helper = null
        _local.value = null
        _remote.value = null
        Thread {
            runCatching { Thread.sleep(400) }
            runCatching { cap?.stopCapture() }
            runCatching { connection?.close() }
            runCatching { connection?.dispose() }
            runCatching { aTrack?.dispose() }
            runCatching { vTrack?.dispose() }
            runCatching { cap?.dispose() }
            runCatching { vSource?.dispose() }
            runCatching { h?.dispose() }
        }.start()
    }

    private fun createPeer(ice: List<PeerConnection.IceServer>) {
        val cfg = PeerConnection.RTCConfiguration(ice).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        pc = factory!!.createPeerConnection(cfg, object : PcAdapter() {
            override fun onIceCandidate(c: IceCandidate?) {
                if (c == null) return
                main.post { sendCandidate(c) }
            }

            override fun onConnectionChange(s: PeerConnection.PeerConnectionState?) {
                main.post {
                    when (s) {
                        PeerConnection.PeerConnectionState.CONNECTED -> connected()
                        PeerConnection.PeerConnectionState.FAILED -> end("Bağlantı kəsildi", true)
                        PeerConnection.PeerConnectionState.DISCONNECTED -> main.postDelayed({
                            if (pc?.connectionState() == PeerConnection.PeerConnectionState.DISCONNECTED) {
                                end("Bağlantı kəsildi", true)
                            }
                        }, 8000)

                        else -> {}
                    }
                }
            }

            override fun onTrack(t: RtpTransceiver?) {
                val track = t?.receiver?.track()
                if (track is VideoTrack) main.post { _remote.value = track }
            }
        }) ?: throw IllegalStateException("Bağlantı yaradılmadı")
    }

    private fun addLocalMedia(ctx: Context, video: Boolean) {
        val f = factory!!
        val connection = pc!!
        val src = f.createAudioSource(MediaConstraints())
        val a = f.createAudioTrack("a0", src)
        audioTrack = a
        connection.addTrack(a, listOf("s0"))
        if (video && ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            val enumerator = Camera2Enumerator(ctx)
            val names = enumerator.deviceNames
            val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull()
            val cap = name?.let { enumerator.createCapturer(it, null) } ?: return
            val h = SurfaceTextureHelper.create("capture", egl!!.eglBaseContext)
            val vs = f.createVideoSource(cap.isScreencast)
            cap.initialize(h, ctx, vs.capturerObserver)
            cap.startCapture(1280, 720, 30)
            val v = f.createVideoTrack("v0", vs)
            capturer = cap
            helper = h
            videoSource = vs
            videoTrack = v
            connection.addTrack(v, listOf("s0"))
            update { it.copy(front = enumerator.isFrontFacing(name)) }
            _local.value = v
        } else {
            update { it.copy(cameraOn = false) }
        }
    }

    private fun constraints(video: Boolean) = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", video.toString()))
    }

    private fun sendCandidate(c: IceCandidate) {
        val map = mapOf<String, Any?>("m" to c.sdpMid, "i" to c.sdpMLineIndex, "c" to c.sdp)
        val ref = callRef
        if (!nodeReady || ref == null) {
            pendingOut.add(map)
        } else {
            ref.child(if (incoming) "calleeCandidates" else "callerCandidates").push().setValue(map)
        }
    }

    private fun addRemoteCandidate(s: DataSnapshot) {
        val sdp = s.child("c").getValue(String::class.java) ?: return
        val candidate = IceCandidate(
            s.child("m").getValue(String::class.java),
            s.child("i").getValue(Int::class.java) ?: 0,
            sdp
        )
        if (remoteSet) pc?.addIceCandidate(candidate) else pendingIn.add(candidate)
    }

    private fun drainCandidates() {
        pendingIn.forEach { pc?.addIceCandidate(it) }
        pendingIn.clear()
    }

    private fun connected() {
        val phase = _state.value.phase
        if (phase != CallPhase.CONNECTING && phase != CallPhase.OUTGOING) return
        cancelTimeout()
        stopRingback()
        update { it.copy(phase = CallPhase.CONNECTED, connectedAt = SystemClock.elapsedRealtime()) }
    }

    private fun arm(ms: Long, action: () -> Unit) {
        cancelTimeout()
        val r = Runnable { action() }
        timeout = r
        main.postDelayed(r, ms)
    }

    private fun cancelTimeout() {
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    private fun startRingback() {
        stopRingback()
        ringback = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70) }.getOrNull()
        ringback?.startTone(ToneGenerator.TONE_SUP_RINGTONE)
    }

    private fun stopRingback() {
        ringback?.let {
            runCatching { it.stopTone() }
            runCatching { it.release() }
        }
        ringback = null
    }

    private fun startAudio(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        previousMode = am.mode
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeaker()
    }

    @Suppress("DEPRECATION")
    private fun applySpeaker() {
        val ctx = appCtx ?: return
        ctx.getSystemService(AudioManager::class.java).isSpeakerphoneOn = _state.value.speaker
    }

    @Suppress("DEPRECATION")
    private fun stopAudio(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.isSpeakerphoneOn = false
        am.mode = previousMode
    }

    private fun listenValue(ref: DatabaseReference, onValue: (DataSnapshot) -> Unit) {
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) = onValue(s)
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addValueEventListener(l)
        cleanups.add { ref.removeEventListener(l) }
    }

    private fun listenChildren(ref: DatabaseReference, onAdd: (DataSnapshot) -> Unit) {
        val l = object : ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, previous: String?) = onAdd(s)
            override fun onChildChanged(s: DataSnapshot, previous: String?) {}
            override fun onChildRemoved(s: DataSnapshot) {}
            override fun onChildMoved(s: DataSnapshot, previous: String?) {}
            override fun onCancelled(e: DatabaseError) {}
        }
        ref.addChildEventListener(l)
        cleanups.add { ref.removeEventListener(l) }
    }

    private suspend fun PeerConnection.makeOffer(c: MediaConstraints): SessionDescription =
        suspendCancellableCoroutine { k ->
            createOffer(object : SdpAdapter() {
                override fun onCreateSuccess(d: SessionDescription?) = k.resume(d!!)
                override fun onCreateFailure(e: String?) = k.resumeWithException(IllegalStateException(e))
            }, c)
        }

    private suspend fun PeerConnection.makeAnswer(c: MediaConstraints): SessionDescription =
        suspendCancellableCoroutine { k ->
            createAnswer(object : SdpAdapter() {
                override fun onCreateSuccess(d: SessionDescription?) = k.resume(d!!)
                override fun onCreateFailure(e: String?) = k.resumeWithException(IllegalStateException(e))
            }, c)
        }

    private suspend fun PeerConnection.setLocal(d: SessionDescription) =
        suspendCancellableCoroutine<Unit> { k ->
            setLocalDescription(object : SdpAdapter() {
                override fun onSetSuccess() = k.resume(Unit)
                override fun onSetFailure(e: String?) = k.resumeWithException(IllegalStateException(e))
            }, d)
        }

    private suspend fun PeerConnection.setRemote(d: SessionDescription) =
        suspendCancellableCoroutine<Unit> { k ->
            setRemoteDescription(object : SdpAdapter() {
                override fun onSetSuccess() = k.resume(Unit)
                override fun onSetFailure(e: String?) = k.resumeWithException(IllegalStateException(e))
            }, d)
        }
}