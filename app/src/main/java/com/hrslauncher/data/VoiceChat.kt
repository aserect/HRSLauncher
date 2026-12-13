package com.hrslauncher.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What voice chat is doing right now. */
sealed interface VoiceState {
    data object Idle : VoiceState
    /** You're calling [name], waiting for them to answer. */
    data class Calling(val uid: String, val name: String) : VoiceState
    /** [name] is calling you. */
    data class Incoming(val uid: String, val name: String) : VoiceState
    data class Connected(val uid: String, val name: String, val muted: Boolean, val since: Long) : VoiceState
}

/**
 * Voice chat with a friend: a direct WebRTC audio call. HRS Online only passes the call setup
 * (offer, answer and network addresses) between the two; the voices go device to device.
 * Works with friends on HRSLauncher or on the website. Keeps going while you play (VoiceService).
 */
object VoiceChat {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state

    private lateinit var app: Context
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var mic: AudioTrack? = null
    private var poll: Job? = null
    private var acct: OnlineAccount? = null
    private val seen = HashSet<String>()
    /** Incoming calls you declined, so they don't ring again: "uid@at". */
    private val declined = HashSet<String>()

    private val ice = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
    )

    fun init(context: Context) { app = context.applicationContext }

    private fun factory(): PeerConnectionFactory = factory ?: run {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        val adm = JavaAudioDeviceModule.builder(app).setUseHardwareAcousticEchoCanceler(true).setUseHardwareNoiseSuppressor(true).createAudioDeviceModule()
        PeerConnectionFactory.builder().setAudioDeviceModule(adm).createPeerConnectionFactory().also { factory = it }
    }

    // ---------- calling ----------

    /** Calls [uid]. Needs the microphone permission already granted. */
    fun call(account: OnlineAccount, uid: String, name: String) {
        if (_state.value !is VoiceState.Idle) return
        acct = account
        _state.value = VoiceState.Calling(uid, name)
        startService(name)
        scope.launch {
            try {
                Online.clearCandidates(account, uid)
                val p = peer(account, uid, "callerCandidates")
                val offer = p.create(offer = true)
                p.setLocal(offer)
                Online.startCall(account, uid, offer.description)
                // wait for the answer (up to a minute), adding their network addresses as they arrive
                poll = scope.launch {
                    val until = System.currentTimeMillis() + 60_000
                    var answered = false
                    while (isActive) {
                        val c = runCatching { Online.call(account, uid) }.getOrNull()
                        if (c == null || c.state == "ended") { end(remote = true); return@launch }
                        if (!answered && c.answer != null) {
                            answered = true
                            p.setRemote(SessionDescription(SessionDescription.Type.ANSWER, c.answer))
                            _state.value = VoiceState.Connected(uid, name, false, System.currentTimeMillis())
                            startService(name)
                        }
                        if (answered) addRemoteCandidates(account, uid, "calleeCandidates")
                        if (!answered && System.currentTimeMillis() > until) { end(); return@launch }
                        delay(if (answered) 2_000 else 1_000)
                    }
                }
            } catch (e: Exception) { end() }
        }
    }

    /** Called now and then while HRSLauncher is open: notices a friend calling you. */
    suspend fun checkIncoming(account: OnlineAccount) {
        if (_state.value !is VoiceState.Idle) return
        // one read: every call addressed to me (not one read per friend, which used up the daily limit)
        for (c in runCatching { Online.incomingCalls(account) }.getOrDefault(emptyList())) {
            val uid = c.from
            val fresh = c.at != null && System.currentTimeMillis() - c.at < 45_000
            if (c.state == "ringing" && c.to == account.uid && fresh && "$uid@${c.at}" !in declined) {
                acct = account
                _state.value = VoiceState.Incoming(uid, Online.nameOf(account, uid))
                return
            }
        }
    }

    fun accept() {
        val s = _state.value as? VoiceState.Incoming ?: return
        val account = acct ?: return
        startService(s.name)
        scope.launch {
            try {
                val c = Online.call(account, s.uid) ?: return@launch end()
                val offer = c.offer ?: return@launch end()
                val p = peer(account, s.uid, "calleeCandidates")
                p.setRemote(SessionDescription(SessionDescription.Type.OFFER, offer))
                val answer = p.create(offer = false)
                p.setLocal(answer)
                Online.answerCall(account, s.uid, answer.description)
                _state.value = VoiceState.Connected(s.uid, s.name, false, System.currentTimeMillis())
                poll = scope.launch {
                    while (isActive) {
                        val now = runCatching { Online.call(account, s.uid) }.getOrNull()
                        if (now == null || now.state == "ended") { end(remote = true); return@launch }
                        addRemoteCandidates(account, s.uid, "callerCandidates")
                        delay(2_000)
                    }
                }
            } catch (e: Exception) { end() }
        }
    }

    /** A friend was calling: if they gave up (or it's too old), stop ringing. */
    suspend fun refreshIncoming(account: OnlineAccount) {
        val s = _state.value as? VoiceState.Incoming ?: return
        val c = runCatching { Online.call(account, s.uid) }.getOrNull()
        val fresh = c?.at != null && System.currentTimeMillis() - c.at < 45_000
        if (c == null || c.state != "ringing" || c.to != account.uid || !fresh) {
            if (_state.value == s) _state.value = VoiceState.Idle
        }
    }

    fun decline() {
        val s = _state.value as? VoiceState.Incoming ?: return
        val account = acct
        scope.launch {
            if (account != null) runCatching { Online.call(account, s.uid)?.at?.let { declined += "${s.uid}@$it" } }
            if (account != null) Online.endCall(account, s.uid)
        }
        _state.value = VoiceState.Idle
    }

    fun toggleMute() {
        val s = _state.value as? VoiceState.Connected ?: return
        mic?.setEnabled(s.muted)
        _state.value = s.copy(muted = !s.muted)
    }

    fun hangUp() = end()

    private fun end(remote: Boolean = false) {
        val s = _state.value
        val uid = when (s) { is VoiceState.Calling -> s.uid; is VoiceState.Connected -> s.uid; is VoiceState.Incoming -> s.uid; else -> null }
        val account = acct
        if (!remote && uid != null && account != null) scope.launch { Online.endCall(account, uid) }
        poll?.cancel(); poll = null
        runCatching { pc?.close() }; pc = null
        runCatching { mic?.dispose() }; mic = null
        seen.clear()
        _state.value = VoiceState.Idle
        (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode = AudioManager.MODE_NORMAL
        runCatching { app.stopService(Intent(app, VoiceService::class.java)) }
    }

    // ---------- WebRTC ----------

    private suspend fun addRemoteCandidates(account: OnlineAccount, uid: String, side: String) {
        val p = pc ?: return
        runCatching { Online.candidates(account, uid, side) }.getOrDefault(emptyList()).forEach { c ->
            if (seen.add(side + c.id)) p.addIceCandidate(IceCandidate(c.sdpMid, c.sdpMLineIndex, c.candidate))
        }
    }

    private fun peer(account: OnlineAccount, uid: String, mySide: String): PeerConnection {
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audio.isSpeakerphoneOn = true
        val f = factory()
        val config = PeerConnection.RTCConfiguration(ice).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN }
        val p = f.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) {
                scope.launch { runCatching { Online.addCandidate(account, uid, mySide, c.sdp, c.sdpMid, c.sdpMLineIndex) } }
            }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                if (s == PeerConnection.IceConnectionState.FAILED) scope.launch { end() }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onDataChannel(d: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
        }) ?: throw IllegalStateException("no peer connection")
        val source = f.createAudioSource(MediaConstraints())
        mic = f.createAudioTrack("mic", source).also { p.addTrack(it, listOf("hrs")) }
        pc = p
        return p
    }

    private suspend fun PeerConnection.create(offer: Boolean): SessionDescription = suspendCancellableCoroutine { cont ->
        val obs = object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) { cont.resume(d) }
            override fun onCreateFailure(e: String?) { cont.resumeWithException(IllegalStateException(e)) }
            override fun onSetSuccess() {}
            override fun onSetFailure(e: String?) {}
        }
        val c = MediaConstraints().apply { mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true")) }
        if (offer) createOffer(obs, c) else createAnswer(obs, c)
    }

    private suspend fun PeerConnection.setDesc(d: SessionDescription, local: Boolean) = suspendCancellableCoroutine { cont ->
        val obs = object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) {}
            override fun onCreateFailure(e: String?) {}
            override fun onSetSuccess() { cont.resume(Unit) }
            override fun onSetFailure(e: String?) { cont.resumeWithException(IllegalStateException(e)) }
        }
        if (local) setLocalDescription(obs, d) else setRemoteDescription(obs, d)
    }

    private suspend fun PeerConnection.setLocal(d: SessionDescription) = setDesc(d, true)
    private suspend fun PeerConnection.setRemote(d: SessionDescription) = setDesc(d, false)

    private fun startService(name: String) {
        val i = Intent(app, VoiceService::class.java).putExtra("name", name)
        runCatching { if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i) else app.startService(i) }
    }
}

/** Keeps a voice chat going while a game is on screen, with a "Hang Up" button in the notification. */
class VoiceService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "hangup") { VoiceChat.hangUp(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("voice", "Voice chat", NotificationManager.IMPORTANCE_LOW))
        val hang = PendingIntent.getService(this, 1, Intent(this, VoiceService::class.java).setAction("hangup"), PendingIntent.FLAG_IMMUTABLE)
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 2, it, PendingIntent.FLAG_IMMUTABLE) }
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "voice") else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = b.setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentTitle("Voice chat")
            .setContentText("With ${intent?.getStringExtra("name") ?: "a friend"}")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Hang Up", hang).build())
            .build()
        if (Build.VERSION.SDK_INT >= 30) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(7, n)
        return START_NOT_STICKY
    }
}
