package com.stationly.core.platform

import android.content.Context
import android.content.SharedPreferences
import androidx.work.WorkManager
import com.google.android.gms.tasks.Task
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.auth.FirebaseAuth
import com.stationly.core.model.UserSelection
import com.stationly.core.model.WidgetState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// Android WidgetManager implementation
class AndroidWidgetManager(
    private val context: Context
) : WidgetManager {
    
    override suspend fun updateWidget(state: WidgetState) {
        val intent = android.content.Intent("com.stationly.mobile.ACTION_UPDATE_WIDGET")
        intent.setComponent(android.content.ComponentName(context.packageName, "com.stationly.mobile.widget.DepartureWidgetProvider"))
        intent.putExtra("ACTION_TYPE", "UPDATE_WIDGET")
        // Which board changed. Without it the receiver has to assume "all of
        // them", and this fires once per processed payload: a refresh over
        // several stops then redrew every placed widget several times each.
        // Blank stays "all", which is what the other two callers mean.
        intent.putExtra("stationId", state.stationId)
        context.sendBroadcast(intent)
    }

    override suspend fun showWaitingState(station: String, line: String) {
        val intent = android.content.Intent("com.stationly.mobile.ACTION_UPDATE_WIDGET")
        intent.setComponent(android.content.ComponentName(context.packageName, "com.stationly.mobile.widget.DepartureWidgetProvider"))
        intent.putExtra("ACTION_TYPE", "SHOW_WAITING_STATE")
        intent.putExtra("stationName", station)
        intent.putExtra("lineName", line)
        context.sendBroadcast(intent)
    }
    
    override suspend fun formatForWidget(predictions: List<UserSelection>): WidgetState {
        return WidgetState(
            stationName = "Loading...",
            lineName = "",
            predictions = emptyList(),
            status = null,
            lastUpdated = System.currentTimeMillis() / 1000
        )
    }

    // No setBoardText: an Android widget cannot draw in the app's own font.
    // The launcher inflates RemoteViews in a restricted context, and TextView
    // loads a font resource only when the context is not restricted, so an
    // `@font` layout is silently drawn in the phone's face (tried on the Fold,
    // 2026-12-27). The interface's default (nothing) stands.

    override suspend fun clearWidgetData() {
        val intent = android.content.Intent("com.stationly.mobile.ACTION_UPDATE_WIDGET")
        intent.setComponent(android.content.ComponentName(context.packageName, "com.stationly.mobile.widget.DepartureWidgetProvider"))
        intent.putExtra("ACTION_TYPE", "CLEAR_WIDGET_DATA")
        context.sendBroadcast(intent)
    }
}

/**
 * Android's FCM topics, and the ledger that is the only record of them.
 *
 * ## Why there is a ledger at all
 * FCM has no "what is this device subscribed to" call. The subscription lives in
 * the Google Play services process, survives the app being killed, updated and
 * uninstalled-with-backup, and outlives the account that asked for it. So the
 * only way to know what we asked for is to write it down, and the only way for
 * the written record to be worth anything is for EVERY path that changes a
 * subscription to maintain it. That is this class, and nothing else should
 * reach `FirebaseMessaging.subscribeToTopic` directly.
 *
 * Two deliberate exceptions, both documented at their call sites:
 *  - `StationlyApplication` subscribes `stationly_all`, tracked by its own
 *    boolean because it is not a board and must never be reconciled away, and
 *  - `FcmMessagingService.onNewToken` re-sends the ledger after a token
 *    rotation, because the new token starts subscribed to nothing.
 *
 * ## The bug this class shipped with
 * [subscribeToTopics] added to the ledger and [unsubscribeFromTopics] did not
 * remove from it, so the record only ever grew. It read as harmless — it is only
 * a list — right up until something diffs against it, at which point a topic
 * that was subscribed, removed and re-added is "already subscribed" and the
 * board it belongs to silently never receives another push.
 */
class AndroidNotificationManager(
    private val context: Context
) : NotificationManager {

    override suspend fun subscribeToTopics(topics: List<String>) {
        if (topics.isEmpty()) return
        val (added, unanswered) = subscribe(topics)
        if (added.isNotEmpty()) writeLedger(readLedger() + added)
        notePending(added = unanswered, settled = added)
    }

    override suspend fun unsubscribeFromTopics(topics: List<String>) {
        if (topics.isEmpty()) return
        // Dropped from the ledger only on success. A failed unsubscribe leaves a
        // live subscription behind, and the ledger entry is the only thing that
        // will ever find it again — the next reconcile sees a topic no board
        // wants and retries. Forgetting it here is how a leak becomes permanent.
        val (removed, _) = unsubscribe(topics)
        if (removed.isNotEmpty()) writeLedger(readLedger() - removed.toSet())
        notePending(added = emptyList(), settled = removed)
    }

    /**
     * The whole set, stated. See [NotificationManager.reconcileTopics].
     *
     * Cheap when there is nothing to do, which is almost always: two set
     * differences over a `SharedPreferences` read, and no FCM call at all. That
     * matters more than it sounds — this runs on every foreground, and it is
     * also what makes upgrade day a no-op. A v1 install arrives with its ledger
     * already written by this same class under this same key, so the diff is
     * empty and nobody re-subscribes anything (risk R6).
     */
    override suspend fun reconcileTopics(desired: List<String>) {
        val ledger = readLedger()
        val plan = TopicLedger.plan(ledger, desired)
        // Asked for while unanswered, and no board wants them now (TopicLedger.stalePending).
        val release = TopicLedger.stalePending(readPending(), desired) - plan.unsubscribe.toSet()
        if (plan.isEmpty && release.isEmpty()) return

        android.util.Log.d(
            TAG,
            "reconcile: +${plan.subscribe.size} -${plan.unsubscribe.size} release ${release.size} " +
                "(ledger ${ledger.size} → ${desired.distinct().size})",
        )
        val (added, unanswered) = subscribe(plan.subscribe)
        val (removed, _) = unsubscribe(plan.unsubscribe + release)
        writeLedger(readLedger() + added - removed.toSet())
        notePending(added = unanswered, settled = added + removed)
    }

    override suspend fun handleNotification(payload: Map<String, String>) {
        // This would be called from FcmMessagingService
        // Would trigger ProcessPredictionsUseCase
    }
    
    override suspend fun registerDevice(): String {
        return try {
            FirebaseMessaging.getInstance().token.await()
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Everything, gone: sign-out, account deletion, forced logout.
     *
     * Deliberately driven off the LEDGER rather than off the selections. They
     * are usually the same set, and when they are not it is because a
     * subscription outlived its board — exactly the row that must not be left
     * behind on a device somebody else is about to sign into.
     */
    override suspend fun clearAllTopics() {
        // All requested first, then a bounded wait. FCM keeps a request and
        // retries it by itself, but its Task stays open until it succeeds, so
        // awaiting without a limit hung a sign-out made offline.
        // The unanswered too: FCM may have carried any of them out since.
        val requests = (readLedger() + readPending()).map { FirebaseMessaging.getInstance().unsubscribeFromTopic(it) }
        withTimeoutOrNull(CLEAR_TOPICS_WAIT_MS) {
            requests.forEach { request ->
                try {
                    request.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e(TAG, "Failed to unsubscribe during teardown", e)
                }
            }
        }
        prefs().edit().remove(KEY_TOPICS).remove(KEY_PENDING).apply()
    }

    // ── the ledger ───────────────────────────────────────────────────────────

    private fun prefs(): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * A COPY. `getStringSet` hands back the live set held by the
     * `SharedPreferences` instance, and mutating it (or holding it across an
     * `apply`) is documented as undefined.
     */
    private fun readLedger(): Set<String> =
        (prefs().getStringSet(KEY_TOPICS, emptySet()) ?: emptySet()).toSet()

    private fun writeLedger(topics: Set<String>) {
        prefs().edit().putStringSet(KEY_TOPICS, HashSet(topics)).apply()
    }

    /** Subscribes asked for with no answer yet (TopicLedger.stalePending). A copy, as [readLedger]. */
    private fun readPending(): Set<String> =
        (prefs().getStringSet(KEY_PENDING, emptySet()) ?: emptySet()).toSet()

    /** [added] now unanswered; [settled] answered either way, so no longer pending. */
    private fun notePending(added: List<String>, settled: List<String>) {
        if (added.isEmpty() && settled.isEmpty()) return
        val before = readPending()
        val after = before - settled.toSet() + added
        if (after != before) prefs().edit().putStringSet(KEY_PENDING, HashSet(after)).apply()
    }

    /** The topics FCM confirmed subscribing within [TOPIC_WAIT_MS], and those with no answer yet. */
    private suspend fun subscribe(topics: List<String>): Pair<List<String>, List<String>> =
        settle(topics, done = "subscribed", failed = "subscribe to") {
            FirebaseMessaging.getInstance().subscribeToTopic(it)
        }

    /** The topics FCM confirmed unsubscribing within [TOPIC_WAIT_MS], and those with no answer yet. */
    private suspend fun unsubscribe(topics: List<String>): Pair<List<String>, List<String>> =
        settle(topics, done = "unsubscribed", failed = "unsubscribe from") {
            FirebaseMessaging.getInstance().unsubscribeFromTopic(it)
        }

    /**
     * Asks FCM for every topic at once, then waits at most [TOPIC_WAIT_MS] for
     * the answers, and returns the topics FCM confirmed.
     *
     * The wait has a limit because a station's delete (and add) waits on this.
     * When Play services cannot be reached FCM keeps the request and retries it
     * by itself ("Topic operation failed: SERVICE_NOT_AVAILABLE. Will retry"),
     * but the Task it hands back stays open until that retry succeeds: 31 s on
     * the Fold on 2026-12-24, with "Deleting Bicester Village" on screen the
     * whole time. [clearAllTopics] learned the same thing from a sign-out made
     * offline.
     *
     * A topic with no answer yet counts as not done, which is the ledger's safe
     * side both ways: an unsubscribe stays in the ledger and a subscribe stays
     * out of it, so the next [reconcileTopics] asks again. Asking FCM twice for
     * the same topic is harmless. Those are returned second: an unanswered
     * subscribe is kept apart, in case FCM carries it out later
     * ([TopicLedger.stalePending]).
     */
    private suspend fun settle(
        topics: List<String>,
        done: String,
        failed: String,
        request: (String) -> Task<Void>,
    ): Pair<List<String>, List<String>> {
        if (topics.isEmpty()) return emptyList<String>() to emptyList()
        // Each asked on its own: one topic whose request throws at once (a bad
        // name, Firebase not ready) counts as failed for that topic, and the
        // rest still go and get their ledger entries (PR #126 review).
        val asked = topics.distinct().mapNotNull { topic ->
            try {
                topic to request(topic)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to $failed $topic", e)
                null
            }
        }
        withTimeoutOrNull(TOPIC_WAIT_MS) {
            for ((_, task) in asked) {
                try {
                    task.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Read from the task below, with the rest.
                }
            }
        }
        val unanswered = asked.filter { (_, task) -> !task.isComplete }.map { it.first }
        return asked.mapNotNull { (topic, task) ->
            when {
                task.isComplete && task.isSuccessful -> {
                    android.util.Log.d(TAG, "$done $topic")
                    topic
                }
                task.isComplete -> {
                    android.util.Log.e(TAG, "Failed to $failed $topic", task.exception)
                    null
                }
                else -> {
                    android.util.Log.w(TAG, "No answer to $failed $topic in $TOPIC_WAIT_MS ms; FCM keeps trying and the next reconcile asks again")
                    null
                }
            }
        } to unanswered
    }

    private companion object {
        const val TAG = "NotificationManager"
        const val CLEAR_TOPICS_WAIT_MS = 5_000L

        /**
         * How long a station's add or delete waits for FCM. A healthy answer
         * takes about 0.3 s; past this FCM is retrying by itself (see [settle]).
         */
        const val TOPIC_WAIT_MS = 3_000L
        const val PREFS = "StationlyPrefs"

        /**
         * The key v1 writes, unchanged and load-bearing. An upgrading device
         * carries its subscriptions in here; renaming it would make every v1
         * install look unsubscribed, and the first reconcile would re-subscribe
         * the lot on upgrade day.
         */
        const val KEY_TOPICS = "fcm_topics"

        /** Subscribes with no answer yet. New in 2.0.x: absent on upgrade, so nothing changes. */
        const val KEY_PENDING = "fcm_topics_pending"
    }
}

/**
 * A stored value as text, whatever type it was written as.
 *
 * `getString` THROWS on a value of another type, and v1 wrote two of the keys
 * the shared code reads here as something else: each `cached_dropdown_*_ts` with
 * `putLong`, and `dismissed_announcement_*` with `putBoolean`. On an upgraded
 * phone the throw failed the station picker ("Couldn't load modes") before it
 * could overwrite the value, so it never healed.
 *
 * Text rather than null: the timestamp and the dismissal are still true.
 */
internal fun SharedPreferences.textOrNull(key: String): String? = try {
    getString(key, null)
} catch (_: ClassCastException) {
    when (val value = all[key]) {
        is Number, is Boolean -> value.toString()
        else -> null
    }
}

// Android StorageManager implementation
class AndroidStorageManager internal constructor(
    /** Opens a prefs file by name; a seam for the test. */
    private val open: (String) -> SharedPreferences,
) : StorageManager {

    constructor(context: Context) : this({ context.getSharedPreferences(it, Context.MODE_PRIVATE) })

    private val prefs: SharedPreferences by lazy { open(PREFS) }
    
    private val json = Json { ignoreUnknownKeys = true }
    
    override suspend fun saveSelections(selections: List<UserSelection>) {
        val jsonStr = json.encodeToString(ListSerializer(UserSelection.serializer()), selections)
        prefs.edit().putString("selections", jsonStr).apply()
    }
    
    override suspend fun loadSelections(): List<UserSelection> {
        val jsonStr = prefs.getString("selections", null) ?: return emptyList()
        return try {
            json.decodeFromString(ListSerializer(UserSelection.serializer()), jsonStr)
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    override suspend fun saveLineStatus(lineId: String, statusJson: String) {
        prefs.edit().putString("line_status_$lineId", statusJson).apply()
    }
    
    override suspend fun loadLineStatus(lineId: String): String? {
        return prefs.getString("line_status_$lineId", null)
    }
    
    override suspend fun clearCache() {
        val editor = prefs.edit()
        prefs.all.keys.filter {
            it.startsWith("line_status_") || it.startsWith("predictions_") || it == "selections"
        }.forEach { editor.remove(it) }
        editor.apply()
    }

    override suspend fun clearAll() {
        prefs.edit().clear().apply()
    }
    
    override suspend fun saveString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
    
    override suspend fun loadString(key: String): String? = prefs.textOrNull(key)

    /**
     * A SEPARATE prefs file, so the logout wipe of the session store misses it.
     * The direct mirror of iOS keeping these in the App Group suite.
     */
    private val durablePrefs by lazy { open(DURABLE_PREFS) }

    override suspend fun saveDurable(key: String, value: String) {
        durablePrefs.edit().putString(key, value).apply()
    }

    override suspend fun loadDurable(key: String): String? = durablePrefs.textOrNull(key)

    override suspend fun removeDurable(key: String) {
        durablePrefs.edit().remove(key).apply()
    }

    /**
     * The two file names, named rather than spelled out at each use.
     *
     * They were four inline literals until AV2-3.5, which is fine right up
     * until something OUTSIDE this class has to agree with one of them. Two
     * things now do: the app's own `AppSettings` (`:android:app`), which reads
     * the theme the shared UI writes, and `V1ThemeCarryOverTest`, which is the
     * only thing that would notice either name drifting.
     *
     * `PREFS` in particular is the file the v1 Android app has been writing
     * since launch. Renaming it does not migrate anything; it abandons it.
     */
    internal companion object {
        const val PREFS = "StationlyPrefs"
        const val DURABLE_PREFS = "stationly_durable_prefs"
    }
}

// Android Platform implementation
actual object Platform {
    /**
     * The process-wide application context, set once by the host's
     * `Application.onCreate` and never reassigned.
     *
     * Public because `:composeApp`'s Android `actual`s need a `Context` and
     * this is already the one place the app has agreed to keep it — every other
     * Android platform service in the codebase (`widgetManager`,
     * `notificationManager`, `storageManager`, `sqlStorage`) is built from it.
     * A second context holder in `composeApp/androidMain` would be a parallel
     * mechanism for a job that already has one, with its own initialisation
     * order to get wrong.
     *
     * `private set` because [initialize] is the only legitimate writer. Reading
     * it before that throws `UninitializedPropertyAccessException` naming this
     * property, which is the right failure: it means the host skipped
     * `Platform.initialize`, and nothing downstream can paper over that.
     */
    lateinit var appContext: Context
        private set

    private var apiKey: String = ""
    private var environment: AppEnvironment = AppEnvironment.PRODUCTION

    fun initialize(context: Context, apiKey: String, environment: AppEnvironment) {
        appContext = context.applicationContext
        this.apiKey = apiKey
        this.environment = environment
    }

    actual val widgetManager: WidgetManager by lazy { AndroidWidgetManager(appContext) }
    actual val notificationManager: NotificationManager by lazy { AndroidNotificationManager(appContext) }
    actual val storageManager: StorageManager by lazy { AndroidStorageManager(appContext) }

    actual val sqlStorage: com.stationly.core.repository.SqlStorage by lazy {
        val driverFactory = DriverFactory(appContext)
        val database = createDatabase(driverFactory)
        com.stationly.core.repository.SqlStorage(database)
    }

    actual fun getPlatformName(): String = "Android"

    /**
     * Read from the installed package rather than `BuildConfig`, because `core`
     * is a shared module and has no `BuildConfig` of the app that includes it.
     * `PackageManager` is the same value the Play Store compares against.
     */
    actual fun appVersion(): String = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0"

    actual fun appBuild(): String = runCatching {
        @Suppress("DEPRECATION")
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionCode.toString()
    }.getOrNull() ?: "0"

    actual fun getApiKey(): String = apiKey
    actual fun getEnvironment(): AppEnvironment = environment
    actual fun getBaseUrl(): String = com.stationly.core.config.AppConfig.apiBaseUrl
    
    /**
     * `forceRefresh = false` is the whole implementation, and it is not laziness.
     *
     * The SDK answers from its cache while the token has more than ~5 minutes
     * left and goes to Google only when it does not, which is exactly the
     * freshness contract [com.stationly.core.platform.Platform.getAuthToken]
     * now states. iOS had to be taught this; Android has always had it for free,
     * which is why the hour-long auto-logout was an iOS-only symptom.
     */
    actual suspend fun getAuthToken(): String? {
        return try {
            val user = FirebaseAuth.getInstance().currentUser
            user?.getIdToken(false)?.await()?.token
        } catch (e: Exception) {
            null
        }
    }

    /** The same call with the cache bypassed. See the expect declaration for
     *  why this is reserved for the 401 retry and never used per-request. */
    actual suspend fun refreshAuthToken(): String? {
        return try {
            val user = FirebaseAuth.getInstance().currentUser
            user?.getIdToken(true)?.await()?.token
        } catch (e: Exception) {
            null
        }
    }

    actual suspend fun signOutFromAuthExpiry(path: String, status: Int, accountGone: Boolean) {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) {
            // Logged with the three facts that identify WHICH request ended the
            // session. Android has never shown the iOS symptom, but it shares
            // the caller — so if this line ever appears here it means the
            // backend labelled an account gone, and that is worth being able to
            // read off a bug report rather than infer.
            android.util.Log.w(
                "Platform",
                "Forced sign-out: path=$path status=$status accountGone=$accountGone"
            )
            auth.signOut()
        }
    }
}