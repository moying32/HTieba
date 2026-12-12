package dev.hydrogen.tieba.data

import android.Manifest
import android.app.*
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.hydrogen.tieba.MainActivity
import dev.hydrogen.tieba.R
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject

internal data class NoticeDestination(val owner: String, val kind: NoticeKind, val thread: String, val post: String, val floor: Boolean)

internal class NoticeReminders(private val context: Context) {
    private val prefs = context.getSharedPreferences("notice_reminders", Context.MODE_PRIVATE)
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    val owner: String? get() = prefs.getString("account", null)
    val generation: String? get() = prefs.getString("generation", null)
    val allowed: Boolean get() = notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(Channel)?.importance != NotificationManager.IMPORTANCE_NONE &&
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    val lastCheck: Long get() = prefs.getLong("checked", 0L)
    val scheduled: Boolean get() = jobs.getPendingJob(Periodic) != null
    val checking: Boolean get() = jobs.getPendingJob(Immediate) != null || activeToken != null && activeToken == generation
    val failed: Boolean get() = prefs.getBoolean("failed", false)

    fun enable(uid: String): Boolean = synchronized(lock) {
        if (uid.isBlank() || !allowed) return@synchronized false
        notifications.createNotificationChannel(NotificationChannel(Channel, "贴吧互动", NotificationManager.IMPORTANCE_DEFAULT))
        if (uid != owner) {
            disable()
            prefs.edit().putString("account", uid).putString("generation", UUID.randomUUID().toString()).apply()
        }
        val service = ComponentName(context, NoticeJobService::class.java)
        val periodic = JobInfo.Builder(Periodic, service).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(30 * 60 * 1000L).setPersisted(true).build()
        val success = runCatching { jobs.schedule(periodic) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
        if (success) checkNow() else disable()
        success
    }

    fun checkNow(): Boolean = synchronized(lock) {
        if (!allowed || owner == null) return@synchronized false
        if (checking) return@synchronized true
        runCatching {
            jobs.schedule(JobInfo.Builder(Immediate, ComponentName(context, NoticeJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()) == JobScheduler.RESULT_SUCCESS
        }.getOrDefault(false)
    }

    fun disable() = synchronized(lock) {
        prefs.edit().clear().apply()
        jobs.cancel(Periodic)
        jobs.cancel(Immediate)
        NoticeKind.entries.forEach { notifications.cancel(Channel, it.ordinal) }
    }

    fun accountChanged(uid: String) = synchronized(lock) {
        if (owner != null && owner != uid) disable()
    }

    fun invalidate(token: String) = synchronized(lock) {
        if (generation == token) disable()
    }

    fun finish(token: String, success: Boolean) = synchronized(lock) {
        if (generation == token) prefs.edit().putBoolean("failed", !success).apply {
            if (success) putLong("checked", System.currentTimeMillis())
        }.apply()
    }

    fun receive(token: String, account: AccountState, kind: NoticeKind, items: List<Notice>, started: Long) = synchronized(lock) {
        val uid = owner ?: return@synchronized
        if (generation != token || !noticeOwnerActive(uid, account, owner) || !allowed) return@synchronized
        val key = kind.name
        val previous = if (!prefs.contains(key)) null else NoticeCursor(prefs.getLong(key, 0), prefs.getStringSet("ids:$key", emptySet()).orEmpty())
        val delta = NoticeCursor.poll(previous, items, started, kind)
        val newest = delta.fresh.maxByOrNull { it.time }
        if (newest != null) deliver(uid, kind, delta.fresh.size, newest)
        prefs.edit().putLong(key, delta.next.time).putStringSet("ids:$key", delta.next.keys).apply()
    }

    private fun deliver(uid: String, kind: NoticeKind, count: Int, newest: Notice) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nonce = UUID.randomUUID().toString()
        val target = JSONObject().put("key", nonce).put("owner", uid).put("thread", newest.threadId)
            .put("post", newest.postId).put("floor", newest.isFloor).toString()
        prefs.edit().putString("target:${kind.name}", target).apply()
        val intent = Intent(context, MainActivity::class.java).setAction(Action).putExtra("ref", nonce)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, kind.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = Notification.Builder(context, Channel).setSmallIcon(R.drawable.ic_interaction_notice)
            .setContentTitle("氢贴吧 · ${kind.label}").setContentText("发现 $count 条新互动，点按查看最新一条")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(pending).setAutoCancel(true).build()
        notifications.notify(Channel, kind.ordinal, note)
    }

    fun destination(intent: Intent): NoticeDestination? = synchronized(lock) {
        if (intent.action != Action) return@synchronized null
        val ref = intent.getStringExtra("ref") ?: return@synchronized null
        for (kind in NoticeKind.entries) {
            val key = "target:${kind.name}"
            val raw = prefs.getString(key, null) ?: continue
            val entry = runCatching { JSONObject(raw) }.getOrNull() ?: continue
            if (entry.optString("key") != ref || entry.optString("owner") != owner) continue
            prefs.edit().remove(key).apply()
            return@synchronized NoticeDestination(entry.getString("owner"), kind, entry.optString("thread"),
                entry.optString("post"), entry.optBoolean("floor"))
        }
        null
    }

    companion object {
        @Volatile var activeToken: String? = null
        private val lock = Any()
        private const val Periodic = 9101
        private const val Immediate = 9102
        private const val Channel = "interaction-reminders"
        const val Action = "dev.hydrogen.tieba.OPEN_INTERACTION"
    }
}

class NoticeJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val reminders = NoticeReminders(applicationContext)
        val token = reminders.generation ?: return false
        val uid = reminders.owner ?: return false
        if (!reminders.allowed || running.isNotEmpty()) return false
        NoticeReminders.activeToken = token
        val started = System.currentTimeMillis() / 1000
        running[params.jobId] = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val success = withTimeoutOrNull(75000) {
                    withContext(Dispatchers.IO) {
                        val api = TiebaApi(LocalStore(applicationContext).installationId)
                        val account = api.verifyLogin()
                        if (!noticeOwnerActive(uid, account, reminders.owner)) {
                            reminders.invalidate(token)
                            return@withContext false
                        }
                        val pages = NoticeKind.entries.mapNotNull { kind ->
                            ensureActive()
                            check(token == reminders.generation)
                            try { kind to api.notices(kind, 1, "0").items }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                        }
                        val verified = api.verifyLogin()
                        if (!noticeOwnerActive(uid, verified, reminders.owner)) {
                            reminders.invalidate(token)
                            return@withContext false
                        }
                        pages.forEach { (kind, items) ->
                            ensureActive()
                            reminders.receive(token, verified, kind, items, started)
                        }
                        pages.size == NoticeKind.entries.size
                    }
                } == true
                reminders.finish(token, success)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: LoginExpiredException) { reminders.invalidate(token) }
            catch (_: Exception) { reminders.finish(token, false) }
            finally {
                if (running[params.jobId] === coroutineContext[Job]) {
                    running.remove(params.jobId)
                    NoticeReminders.activeToken = null
                    jobFinished(params, false)
                }
            }
        }
        running[params.jobId]?.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.let {
            NoticeReminders.activeToken = null
            it.cancel()
        }
        return false
    }

    override fun onDestroy() {
        if (running.isNotEmpty()) NoticeReminders.activeToken = null
        running.clear()
        scope.cancel()
        super.onDestroy()
    }
}
