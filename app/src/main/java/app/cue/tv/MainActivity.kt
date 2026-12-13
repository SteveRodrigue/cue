package app.cue.tv

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private val vm: AppVm by viewModels()
    override fun onResume() { super.onResume(); vm.ratingsVersion.value++; vm.checkQuestion() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scheduleNightly(this)
        setContent { App() }
    }
}

sealed interface Screen {
    data object Home : Screen
    data class Detail(val title: Title) : Screen
}

class AppVm(app: Application) : AndroidViewModel(app) {
    val catalog = MutableStateFlow<Catalog?>(null)
    val syncing = MutableStateFlow<Pair<Int, String>?>(null)
    val error = MutableStateFlow<String?>(null)
    val taste = Taste(app)
    val ratingsVersion = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            val c = withContext(Dispatchers.IO) {
                seedYoutube(app)
                if (!YtSync.file(app).exists()) runCatching { YtSync.run(app) }
                Catalog.load(app)?.also { taste.prepare(it); it.homeRows }
            }
            catalog.value = c
            // If the nightly refresh was missed (device off / source unreachable), refresh right at launch
            if (c == null || c.needsSync() || System.currentTimeMillis() - c.updated > 20 * 3_600_000L) refresh()
        }
        // Settings changes: services, country or metadata language need new data; the rest only re-filters what is loaded
        viewModelScope.launch {
            Settings.version.drop(1).collectLatest {
                delay(250) // coalesce quick successive changes
                applySettings()
            }
        }
    }

    private suspend fun applySettings() {
        val c = catalog.value ?: return
        if (c.needsSync()) { refresh(); return }
        catalog.value = withContext(Dispatchers.Default) { c.rebuild().also { taste.prepare(it); it.homeRows } }
        ratingsVersion.value++
    }

    fun refresh(again: Boolean = true) {
        if (syncing.value != null) return
        error.value = null
        syncing.value = 0 to "Preparing catalog"
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { YtSync.run(getApplication()) }
                runCatching { Sync.run(getApplication()) { p, m -> syncing.value = p to m } }
            }
            ok.onFailure { error.value = "Update failed: ${it.message?.take(120)}" }
            catalog.value = withContext(Dispatchers.IO) {
                Catalog.load(getApplication())?.also { taste.loadSimilar(); taste.prepare(it); it.homeRows }
            } ?: catalog.value
            ratingsVersion.value++
            syncing.value = null
            // The settings may have changed while the sync was running
            if (again && ok.isSuccess && catalog.value?.needsSync() == true) refresh(again = false)
        }
    }

    /** Recorded when a title is opened from the catalog; on return the app asks "did you watch it?". */
    val question = MutableStateFlow<Title?>(null)
    fun opened(t: Title) { taste.markOpened(t); ratingsVersion.value++ }
    fun checkQuestion() { catalog.value?.let { question.value = taste.pendingQuestion(it) } }
    fun answer(t: Title, finished: Boolean, still: Boolean, r: Int?) {
        when {
            finished -> { taste.markFinished(t); if (r != null) taste.setRating(t, r) }
            still -> taste.markStillWatching(t)
            else -> taste.markNotWatched(t)
        }
        question.value = null
        ratingsVersion.value++
    }

    private fun seedYoutube(app: Application) {
        val a = YtSync.curated(app)
        for (i in 0 until a.length()) a.getJSONObject(i).let { e ->
            val n = e.optInt("progress"); if (n > 0) taste.seedEpisode("yt:" + e.getString("playlist"), n)
        }
    }

    fun ytEpisode(t: Title, n: Int) { taste.setEpisode(t, n); taste.markOpened(t); taste.markStillWatching(t); ratingsVersion.value++ }
    fun ytAnswer(t: Title, nextEpisode: Int?) {
        if (nextEpisode != null) taste.setEpisode(t, nextEpisode)
        taste.markStillWatching(t); question.value = null; ratingsVersion.value++
    }

    fun finish(t: Title) { taste.markFinished(t); ratingsVersion.value++ }
    fun setWatched(t: Title, on: Boolean) { taste.setWatched(t, on); ratingsVersion.value++ }
    fun setWatching(t: Title, on: Boolean) { taste.setWatching(t, on); ratingsVersion.value++ }
    /** Quick-mark menu opened by long-pressing a card. */
    val quick = MutableStateFlow<Title?>(null)
    fun setListed(t: Title, on: Boolean) { taste.setListed(t, on); ratingsVersion.value++ }
    /** Whether the "Tonight" dialog is open */
    val tonight = MutableStateFlow(false)
    fun drop(t: Title) { taste.dropFromWatching(t); ratingsVersion.value++ }

    fun rate(t: Title, r: Int?) {
        taste.setRating(t, r)
        ratingsVersion.value++
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { YtSync.run(applicationContext) }
        runCatching { Sync.run(applicationContext) }.fold({ Result.success() }, { Result.retry() })
    }
}

fun scheduleNightly(ctx: Context) {
    val req = PeriodicWorkRequestBuilder<SyncWorker>(24, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInitialDelay(6, TimeUnit.HOURS)
        .build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("nightly-sync", ExistingPeriodicWorkPolicy.KEEP, req)
}
