package dev.hydrogen.tieba.data

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import dev.hydrogen.tieba.MainActivity
import java.time.Duration
import java.time.ZonedDateTime
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex

internal object ForumSignExecution {
    val mutex = Mutex()
}

internal class ForumSignSchedule(private val context: Context) {
    private val prefs = context.getSharedPreferences("sign_schedule", Context.MODE_PRIVATE)
    private val jobs = context.getSystemService(JobScheduler::class.java)
    var owner: String
        get() = prefs.getString("owner", "").orEmpty()
        set(value) {
            if (value == owner) return
            prefs.edit().putString("owner", value).apply()
            schedule()
        }

    fun minute(uid: String) = prefs.getInt("minute:$uid", -1)
    fun skips(uid: String) = prefs.getStringSet("skips:$uid", emptySet()).orEmpty().toSet()
    fun latest(uid: String) = prefs.getString("latest:$uid", "").orEmpty()
    fun setMinute(uid: String, value: Int) {
        if (uid.isBlank() || uid != owner) return
        prefs.edit().putInt("minute:$uid", value).apply()
        schedule()
    }
    fun setSkips(uid: String, names: Set<String>) {
        if (uid.isNotBlank() && uid == owner) prefs.edit().putStringSet("skips:$uid", names).apply()
    }
    fun record(uid: String, message: String) {
        if (uid == owner) prefs.edit().putString("latest:$uid", "${today()} · $message").apply()
    }
    private fun alreadyRan(uid: String) = prefs.getString("last_day:$uid", "") == today()
    fun begin(uid: String): Boolean {
        if (uid != owner || minute(uid) < 0 || alreadyRan(uid) || AccountWritePolicy.readOnly) return false
        return prefs.edit().putString("last_day:$uid", today()).commit()
    }
    fun schedule(nextDay: Boolean = false) {
        val uid = owner
        val minute = minute(uid)
        if (uid.isBlank() || minute !in 0..1439 || AccountWritePolicy.readOnly) { jobs.cancel(JobId); return }
        val now = ZonedDateTime.now(Zone)
        var whenDue = now.toLocalDate().atStartOfDay(Zone).plusMinutes(minute.toLong())
        if (nextDay || alreadyRan(uid) || !whenDue.isAfter(now)) whenDue = whenDue.plusDays(1)
        val job = JobInfo.Builder(JobId, ComponentName(context, ForumSignJobService::class.java))
            .setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(Duration.between(now, whenDue).toMillis().coerceAtLeast(1)).build()
        if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) record(uid, "系统未接受定时任务")
    }

    companion object {
        private val Zone = ZoneId.of("Asia/Shanghai")
        private const val JobId = 94107
        fun today() = ZonedDateTime.now(Zone).toLocalDate().toString()
    }
}

class ForumSignJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val schedule = ForumSignSchedule(applicationContext)
        val owner = schedule.owner
        if (task?.isActive == true || owner.isBlank() || schedule.minute(owner) < 0 || AccountWritePolicy.readOnly) return false
        task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                withTimeout(150_000) {
                    val mutex = ForumSignExecution.mutex
                    mutex.lock()
                    try {
                        if (!withContext(Dispatchers.IO) { schedule.begin(owner) }) return@withTimeout
                        val api = TiebaApi(LocalStore(applicationContext).installationId)
                        val session = api.writeSession(owner)
                        val day = ForumSignSchedule.today()
                        fun shouldStop() = schedule.owner != owner || schedule.minute(owner) < 0 || AccountWritePolicy.readOnly || ForumSignSchedule.today() != day
                        val readback = api.verifyForumSignStatuses(session)
                        readback.error?.let { throw it }
                        val entries = prepareForumSigns(readback.forums.filterNot { it.name in schedule.skips(owner) }, emptyList(), ForumSignMode.All)
                        val result = runForumSignBatch(requireKnownUnsigned(entries), shouldStop = ::shouldStop,
                            sign = { forum -> api.signForum(forum.name, session.tbs, session) }, onProgress = {})
                        result.error?.let { throw it }
                        val signed = result.entries.count { it.status == ForumSignStatus.Signed }
                        val failed = result.entries.count { it.status == ForumSignStatus.Failed }
                        schedule.record(owner, if (result.stopped) "定时签到已停止，确认成功 $signed 个吧"
                            else "定时签到结束，成功 $signed 个吧，失败 $failed 个吧")
                    } finally { mutex.unlock() }
                }
            } catch (_: TimeoutCancellationException) { schedule.record(owner, "定时签到超时，请在签到页核对") }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { schedule.record(owner, "定时签到未完成，请在签到页检查账号与签到状态") }
            finally {
                if (task != null) {
                    task = null
                    jobFinished(params, false)
                    schedule.schedule(nextDay = true)
                }
            }
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val stopped = task
        task = null
        stopped?.cancel()
        ForumSignSchedule(applicationContext).schedule()
        return false
    }

    override fun onDestroy() { task = null; scope.cancel(); super.onDestroy() }
}

class ForumSignTileService : TileService() {
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated") // Android 8–13 require the Intent overload.
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).setAction(Action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        unlockAndRun {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 94107, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    companion object { const val Action = "dev.hydrogen.tieba.OPEN_SIGN_IN" }
}
