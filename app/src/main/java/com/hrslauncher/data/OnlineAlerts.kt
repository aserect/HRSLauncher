package com.hrslauncher.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hrslauncher.MainActivity
import com.hrslauncher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pop-up notifications for HRS Online while you're in a game (or anywhere outside HRSLauncher):
 * a friend calling you (with Answer / Decline), and new messages from friends.
 * HRS Online can't push to the device, so this checks every few seconds while HRSLauncher runs.
 */
object OnlineAlerts {
    const val ACTION_ANSWER = "com.hrslauncher.ANSWER_CALL"
    const val ACTION_DECLINE = "com.hrslauncher.DECLINE_CALL"
    private const val CH_CALLS = "hrs_calls"
    private const val CH_MESSAGES = "hrs_messages"
    private const val ID_CALL = 4101
    private const val ID_MESSAGE_BASE = 4200

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var app: Context
    private var job: Job? = null
    private var watchingFor: String? = null
    @Volatile private var foreground = true

    /** Newest message time seen per friend; the first look only sets the starting point. */
    private val lastSeen = HashMap<String, Long>()
    private val names = HashMap<String, String>()
    private var friends: List<String> = emptyList()
    private var friendsAt = 0L

    fun init(context: Context) {
        app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_CALLS, "Calls", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "A friend calling you on HRS Online"
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    enableVibration(true)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "New messages from friends on HRS Online"
                }
            )
        }
        // the call notification follows the call: shown while ringing (and you're not in HRSLauncher)
        scope.launch {
            VoiceChat.state.collect { updateCallNotification() }
        }
    }

    /** Starts checking for calls and messages for this account (does nothing if already running). */
    fun start(acct: OnlineAccount) {
        if (job?.isActive == true && watchingFor == acct.uid) return
        job?.cancel()
        watchingFor = acct.uid
        lastSeen.clear()
        job = scope.launch {
            var tick = 0
            while (true) {
                // In front, the launcher's own check finds calls; behind a game, this one does.
                if (!foreground) runCatching { VoiceChat.checkIncoming(acct) }
                runCatching { VoiceChat.refreshIncoming(acct) }
                // messages: only while you're away from HRSLauncher (inside, the chats show them), every ~48 s
                if (!foreground && tick % 6 == 0) runCatching { checkMessages(acct) }
                tick++
                delay(8_000)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null; watchingFor = null
        NotificationManagerCompat.from(app).cancel(ID_CALL)
    }

    /** HRSLauncher came to the front (true) or went behind a game / another app (false). */
    fun setForeground(v: Boolean) {
        foreground = v
        if (::app.isInitialized) updateCallNotification()
    }

    private suspend fun checkMessages(acct: OnlineAccount) {
        val now = System.currentTimeMillis()
        if (now - friendsAt > 600_000) { friends = Online.friendIds(acct); friendsAt = now }
        for (uid in friends) {
            val m = Online.latestMessage(acct, uid) ?: continue
            val prev = lastSeen[uid]
            if (prev == null || m.at > prev) lastSeen[uid] = m.at
            if (prev == null || m.at <= prev || m.from == acct.uid) continue
            val name = names[uid] ?: Online.nameOf(acct, uid).also { names[uid] = it }
            showMessage(uid, name, m.text)
        }
    }

    private fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(app).areNotificationsEnabled()

    private fun openLauncher(action: String? = null, code: Int = 0): PendingIntent =
        PendingIntent.getActivity(
            app, code,
            Intent(app, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun updateCallNotification() {
        val s = VoiceChat.state.value
        val nm = NotificationManagerCompat.from(app)
        if (s !is VoiceState.Incoming || foreground || !canNotify()) {
            nm.cancel(ID_CALL)
            return
        }
        val decline = PendingIntent.getBroadcast(
            app, 2, Intent(app, OnlineAlertsReceiver::class.java).setAction(ACTION_DECLINE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(app, CH_CALLS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${s.name} is calling")
            .setContentText("Voice chat on HRS Online")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(true)
            .setTimeoutAfter(45_000)
            .setContentIntent(openLauncher())
            .addAction(0, "Answer", openLauncher(ACTION_ANSWER, 1))
            .addAction(0, "Decline", decline)
            .build()
        n.flags = n.flags or android.app.Notification.FLAG_INSISTENT   // keeps ringing until answered
        runCatching { nm.notify(ID_CALL, n) }
    }

    private fun showMessage(uid: String, name: String, text: String) {
        if (!canNotify()) return
        val n = NotificationCompat.Builder(app, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openLauncher(code = 10))
            .build()
        runCatching { NotificationManagerCompat.from(app).notify(ID_MESSAGE_BASE + (uid.hashCode() and 0xFFF), n) }
    }
}

/** Decline from the call notification. */
class OnlineAlertsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == OnlineAlerts.ACTION_DECLINE) VoiceChat.decline()
    }
}
