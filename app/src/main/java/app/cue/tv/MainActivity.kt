package app.cue.tv

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.widget.Toast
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
    override fun onResume() { super.onResume(); vm.ratingsVersion.value++; vm.checkQuestion(); vm.reloadIfNewer() }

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
    /** True while the first-run choice (country, services) is pending; nothing is downloaded until it is made. */
    val needsSetup = MutableStateFlow(false)
    /** Progress (0..100) of an original-language lookup, or null when none is running. */
    val langLookup = MutableStateFlow<Int?>(null)

    init {
        viewModelScope.launch {
            val c = withContext(Dispatchers.IO) {
                seedYoutube(app)
                if (Settings.setupDone && !YtSync.file(app).exists()) runCatching { YtSync.run(app) }
                loadCatalog()
            }
            catalog.value = c
            // Android may have closed the app while a title was playing: onResume then came before the catalog
            checkQuestion()
            if (!Settings.setupDone) {
                if (c == null) { needsSetup.value = true; return@launch }
                // An app that already has a catalog keeps its country and services
                Settings.adoptExisting(c.built?.country, c.built?.providers ?: emptySet())
            }
            // If the nightly refresh was missed (device off / source unreachable), refresh right at launch
            if (c == null || c.needsSync() || System.currentTimeMillis() - c.updated > 20 * 3_600_000L) refresh()
        }
        // Settings changes: services, country or metadata language need new data; the rest only re-filters what is loaded
        viewModelScope.launch {
            Settings.version.drop(1).collectLatest {
                delay(250) // coalesce quick successive changes
                MediaWatch.followSetting(app)
                applySettings()
                ensureLanguages()
            }
        }
    }

    /** Modification time of the catalog file that was loaded last. */
    @Volatile private var loadedFile = 0L

    private fun loadCatalog(): Catalog? {
        loadedFile = Sync.catalogFile(getApplication()).lastModified()
        return Catalog.load(getApplication())?.also { taste.prepare(it); it.homeRows }
    }

    /** Shows the catalog the nightly refresh downloaded while the app stayed open in the background. */
    fun reloadIfNewer() {
        if (catalog.value == null || syncing.value != null) return
        viewModelScope.launch {
            val c = withContext(Dispatchers.IO) {
                if (Sync.catalogFile(getApplication()).lastModified() == loadedFile) return@withContext null
                taste.loadSimilar()
                loadCatalog()
            }
            // A refresh that started meanwhile loads its own result
            if (c == null || syncing.value != null) return@launch
            catalog.value = c
            ratingsVersion.value++
            ensureLanguages()
        }
    }

    private suspend fun applySettings() {
        val c = catalog.value ?: return
        if (c.needsSync()) { refresh(); return }
        // YouTube series were turned on and have never been downloaded
        val withYoutube = withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            if (!Settings.youtube || YtSync.file(app).exists()) return@withContext null
            runCatching { YtSync.run(app) }
            if (YtSync.file(app).exists()) Catalog.load(app) else null
        }
        catalog.value = withContext(Dispatchers.Default) { (withYoutube ?: c.rebuild()).also { taste.prepare(it); it.homeRows } }
        ratingsVersion.value++
    }

    /** Ends the first-run flow: stores the choice and starts the first download for exactly that country and those services. */
    fun finishSetup(country: String, codes: Set<String>) {
        Settings.completeSetup(country, codes)
        needsSetup.value = false
        refresh()
    }

    /**
     * Original-language lookup, only while an original-language filter is on: titles whose language is not cached yet are
     * looked up on Wikidata, then the catalog is rebuilt with the languages so the filter applies to them.
     * Titles whose language stays unknown are never hidden.
     */
    @Volatile private var lookingUp = false

    private fun ensureLanguages() {
        val c = catalog.value ?: return
        // Nothing is downloaded until the filter is on and at least one language is selected
        if (Settings.langMode == LangMode.OFF || Settings.langs.isEmpty() || lookingUp || syncing.value != null) return
        lookingUp = true
        viewModelScope.launch {
            try {
                val missing = withContext(Dispatchers.IO) { Languages.missing(getApplication(), c.raw) }
                if (missing.isEmpty()) return@launch
                langLookup.value = 0
                withContext(Dispatchers.IO) { Languages.lookup(getApplication(), missing) { langLookup.value = it } }
                catalog.value = withContext(Dispatchers.Default) {
                    val cur = catalog.value ?: return@withContext null
                    cur.withRaw(Languages.apply(getApplication(), cur.raw)).also { taste.prepare(it); it.homeRows }
                } ?: catalog.value
                ratingsVersion.value++
            } finally {
                langLookup.value = null
                lookingUp = false
            }
        }
    }

    fun refresh(again: Boolean = true) {
        if (syncing.value != null || !Settings.setupDone) return
        error.value = null
        syncing.value = 0 to "Preparing catalog"
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { YtSync.run(getApplication()) }
                runCatching { Sync.run(getApplication()) { p, m -> syncing.value = p to m } }
            }
            ok.onFailure {
                val message = "Update failed: ${it.message?.take(120)}"
                error.value = message
                // With a catalog on screen, the error page is not shown
                if (catalog.value != null) Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()
            }
            catalog.value = withContext(Dispatchers.IO) {
                taste.loadSimilar()
                loadCatalog()
            } ?: catalog.value
            ratingsVersion.value++
            syncing.value = null
            ensureLanguages()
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
    /** Whether the lists and Tonight also show watched titles */
    val showWatched = MutableStateFlow(taste.showWatched)
    fun setShowWatched(on: Boolean) { taste.showWatched = on; showWatched.value = on }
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
        if (!Settings.setupDone) return@withContext Result.success() // nothing is downloaded before the first-run choice
        runCatching { YtSync.run(applicationContext) }
        runCatching { Sync.run(applicationContext) }
            .fold({ Result.success() }, { if (runAttemptCount < 3) Result.retry() else Result.failure() })
    }
}

fun scheduleNightly(ctx: Context) {
    val req = PeriodicWorkRequestBuilder<SyncWorker>(24, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInitialDelay(6, TimeUnit.HOURS)
        .build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("nightly-sync", ExistingPeriodicWorkPolicy.KEEP, req)
}
