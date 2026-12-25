package dev.powerfulcalendar.ui.v2

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import dev.powerfulcalendar.ai.AiBatchRunner
import dev.powerfulcalendar.ai.AiClient
import dev.powerfulcalendar.ai.AiChatMessage
import dev.powerfulcalendar.ai.AiChatHistoryStore
import dev.powerfulcalendar.ai.ChatProposalIntent
import dev.powerfulcalendar.ai.AiFileFallbackConsent
import dev.powerfulcalendar.ai.AiDraftService
import dev.powerfulcalendar.ai.AiInterpretation
import dev.powerfulcalendar.ai.AiSettingsStore
import dev.powerfulcalendar.core.BackupEnvelope
import dev.powerfulcalendar.interop.SafBackupReader
import dev.powerfulcalendar.core.DeckController
import dev.powerfulcalendar.core.DraftForm
import dev.powerfulcalendar.core.DraftOperation
import dev.powerfulcalendar.core.EditSession
import dev.powerfulcalendar.core.EditorSelection
import dev.powerfulcalendar.core.FormalEventSearch
import dev.powerfulcalendar.core.LegacyBackupConsentRequired
import dev.powerfulcalendar.core.NewEventEditSession
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.core.RecurrenceEngine
import dev.powerfulcalendar.core.RecurrenceEditScope
import dev.powerfulcalendar.core.StoreDeckPersistence
import dev.powerfulcalendar.core.TemporalKind
import dev.powerfulcalendar.core.TemporalRecord
import dev.powerfulcalendar.core.TemporalText
import dev.powerfulcalendar.core.TimelineCoordinate
import dev.powerfulcalendar.data.CalendarEvent
import dev.powerfulcalendar.data.LegacyImporter
import dev.powerfulcalendar.interop.IcsCodec
import dev.powerfulcalendar.interop.IcsImportPlanner
import dev.powerfulcalendar.interop.ImportCheckpoint
import dev.powerfulcalendar.interop.AiFileEvidence
import dev.powerfulcalendar.interop.AiFileEvidenceReader
import dev.powerfulcalendar.interop.SystemCalendar
import dev.powerfulcalendar.interop.TextParser
import dev.powerfulcalendar.reminders.ReminderScheduler
import dev.powerfulcalendar.ai.AiChatActionParser
import dev.powerfulcalendar.ai.AiChatIntentRouting
import dev.powerfulcalendar.ai.AiConversationWindow
import dev.powerfulcalendar.BuildConfig
import dev.powerfocus.ai.AiStreamingClient
import dev.powerfocus.ai.ImageCompressor
import dev.powerfocus.ai.LocalContextSnapshot
import dev.powerfocus.ai.PowerFocusAiAction
import dev.powerfocus.ai.PowerFocusAiRouter
import dev.powerfocus.ai.StreamChunk
import dev.powerfocus.bookkeeping.BookkeepingScreen
import dev.powerfocus.bookkeeping.BookkeepingStore
import dev.powerfocus.bookkeeping.LedgerEntry
import dev.powerfocus.course.CourseImportDialog
import dev.powerfocus.ergonomics.NavModuleId
import dev.powerfocus.ergonomics.NavigationLayoutController
import dev.powerfocus.ergonomics.NavigationLayoutPrefs
import dev.powerfocus.ergonomics.PowerFocusAppearanceSettings
import dev.powerfocus.ergonomics.PowerFocusBookkeepingSettings
import dev.powerfocus.ergonomics.PowerFocusScheduleReminderSettings
import dev.powerfocus.ergonomics.PowerFocusSettingsSections
import dev.powerfocus.ergonomics.PowerFocusUnifiedBackupSettings
import dev.powerfocus.ergonomics.PowerFocusUpdateAndHelpSettings
import dev.powerfocus.focus.FocusLaunchTarget
import dev.powerfocus.focus.FocusScreen
import dev.powerfocus.focus.FocusSessionRecord
import dev.powerfocus.focus.FocusStore
import dev.powerfocus.focus.FocusTimelineBridge
import dev.powerfocus.focus.FocusTimerMode
import dev.powerfocus.monitor.MonitorScreen
import dev.powerfocus.monitor.MonitorStore
import dev.powerfocus.onboarding.GuidedOnboardingDialog
import dev.powerfocus.onboarding.OnboardingPrefs
import dev.powerfocus.onboarding.UsageManualDialog
import dev.powerfocus.onboarding.UserAgreementDialog
import dev.powerfocus.stats.StatsScreen
import dev.powerfocus.theme.Handedness
import dev.powerfocus.theme.PowerFocusThemeController
import dev.powerfocus.theme.QuickSkinPickerDialog
import dev.powerfocus.update.GitHubReleaseUpdateClient
import dev.powerfocus.update.ReleaseInfo
import dev.powerfocus.update.ReleaseUpdateDialog
import dev.powerfocus.update.UpdateCheckResult
import dev.powerfocus.update.UpdatePrefs
import dev.powerfocus.widget.WidgetRefresher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Process-wide store: alarms, boot receivers and the UI must agree on one database and one token. */
object PowerCalStores {
    @Volatile
    private var instance: PowerStore? = null

    /**
     * Batch work outlives the composition that started it. A rotation or a dismissed dialog must
     * not cancel a batch mid-flight and leave the deck locked behind a dead coroutine.
     */
    val appScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    fun get(context: Context): PowerStore = instance ?: synchronized(this) {
        instance ?: PowerStore(context.applicationContext).also { instance = it }
    }
}

private enum class Page { TIMELINE, MONTH, FOCUS, LEDGER, STATS, MONITOR, MEMO, AI, TOOLS }

private data class BatchReview(val mode: AiBatchRunner.Mode, val cards: List<dev.powerfulcalendar.core.DraftCard>)

internal class LifecycleCheckpointGate {
    private var checkpointedSession: Any? = null
    fun onStart() { checkpointedSession = null }
    fun shouldCheckpoint(session: Any): Boolean {
        if (checkpointedSession === session) return false
        checkpointedSession = session
        return true
    }
}

internal data class ReminderDisplay(val record: TemporalRecord, val intent: PowerStore.ScheduleIntent?, val execution: String?)
internal data class UiDiagnostics(val nextSequence: Long = 1, val identities: Long = 0, val reminders: List<ReminderDisplay> = emptyList())

private data class AppData(
    val records: List<TemporalRecord>,
    val pending: Int,
    val locked: Boolean,
    val session: PowerStore.AiSession?,
    val cards: List<dev.powerfulcalendar.core.DraftCard>,
    val diagnostics: UiDiagnostics
)

@Composable
fun PowerCalApp(
    store: PowerStore,
    nativeRecoverySignal: Int = 0,
    externalFocusLaunch: FocusLaunchTarget? = null,
    onExternalFocusLaunchConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val focusStore = remember(appContext) { FocusStore.get(appContext) }
    val ledgerStore = remember(appContext) { BookkeepingStore.get(appContext) }
    val monitorStore = remember(appContext) { MonitorStore.get(appContext) }
    var focusLaunchRequest by remember { mutableStateOf<FocusLaunchTarget?>(null) }
    var messageUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var streamingReply by remember { mutableStateOf<String?>(null) }
    var attachedImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var visionDirectMode by rememberSaveable { mutableStateOf(true) }
    val initialOnboarding = remember(appContext) { OnboardingPrefs.load(appContext) }
    var agreementGateOpen by rememberSaveable { mutableStateOf(!initialOnboarding.agreementAccepted) }
    var agreementReadOnlyOpen by rememberSaveable { mutableStateOf(false) }
    var guidedOnboardingOpen by rememberSaveable {
        mutableStateOf(initialOnboarding.agreementAccepted && !initialOnboarding.onboardingCompleted)
    }
    var usageManualOpen by rememberSaveable { mutableStateOf(false) }
    var quickSkinPickerOpen by rememberSaveable { mutableStateOf(false) }
    var courseImportOpen by rememberSaveable { mutableStateOf(false) }
    var coldStartUpdateRelease by remember { mutableStateOf<ReleaseInfo?>(null) }
    var coldStartAutoDownload by remember { mutableStateOf(false) }

    // Non-blocking background check against PowerFocus's own official GitHub Releases on cold start.
    // Silent when up-to-date or offline; never blocks entering the app.
    LaunchedEffect(Unit) {
        val updateCfg = UpdatePrefs.load(appContext)
        if (!updateCfg.autoCheckOnLaunch) return@LaunchedEffect
        val checkResult = withContext(Dispatchers.IO) {
            runCatching {
                GitHubReleaseUpdateClient.checkLatestOfficialRelease(
                    config = updateCfg,
                    currentVersionCode = BuildConfig.VERSION_CODE
                )
            }.getOrElse {
                UpdateCheckResult.OfflineOrFailed(it.message ?: "offline", isNetworkError = true)
            }
        }
        when (checkResult) {
            is UpdateCheckResult.UpdateAvailable -> {
                UpdatePrefs.recordCheckStatus(
                    appContext,
                    "发现正式新版 v${checkResult.release.versionName} (versionCode ${checkResult.release.versionCode})"
                )
                coldStartAutoDownload = updateCfg.autoDownload
                coldStartUpdateRelease = checkResult.release
            }
            is UpdateCheckResult.UpToDate -> {
                UpdatePrefs.recordCheckStatus(
                    appContext,
                    "已是最新正式版本（versionCode ${BuildConfig.VERSION_CODE}）"
                )
            }
            is UpdateCheckResult.OfflineOrFailed -> {
                // Silent on cold start so offline launch is never interrupted
                UpdatePrefs.recordCheckStatus(appContext, "冷启动检查未完成：${checkResult.message}")
            }
        }
    }
    // Re-read on composition so sessions opened after a timezone change capture the current zone.
    val zone = ZoneId.systemDefault()
    val scope = rememberCoroutineScope()
    val controller = remember(store) { DeckController(StoreDeckPersistence(store)) }
    val effects = LocalGlassEffects.current
    val skins = remember(appContext) { SkinPackageManager(appContext) }
    var skinChoices by remember { mutableStateOf(skins.installed()) }
    var selectedSkin by remember { mutableStateOf(skins.currentId()) }
    var skinToDelete by remember { mutableStateOf<InstalledSkin?>(null) }
    var skinToActivate by remember { mutableStateOf<InstalledSkin?>(null) }

    var page by rememberSaveable { mutableStateOf(Page.TIMELINE.name) }
    var records by remember { mutableStateOf<List<TemporalRecord>>(emptyList()) }
    var pendingCount by remember { mutableIntStateOf(0) }
    var aiLocked by remember { mutableStateOf(false) }
    var aiSession by remember { mutableStateOf<PowerStore.AiSession?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var message by remember { mutableStateOf<String?>(null) }

    fun showNotice(text: String, undo: (() -> Unit)? = null) {
        message = text
        messageUndo = undo
    }

    LaunchedEffect(externalFocusLaunch) {
        if (externalFocusLaunch != null) {
            focusLaunchRequest = externalFocusLaunch
            page = Page.FOCUS.name
            onExternalFocusLaunchConsumed()
        }
    }

    // The Activity has persisted the native selection independently of the Web layer.
    LaunchedEffect(nativeRecoverySignal) {
        if (nativeRecoverySignal > 0) {
            selectedSkin = skins.currentId()
            skinToActivate = null
            page = Page.TOOLS.name
            message = "已通过双指交替敲击恢复原生皮肤，日历数据及已安装皮肤均保留。"
        }
    }
    var deckOpen by rememberSaveable { mutableStateOf(false) }
    var deckInitialId by rememberSaveable { mutableStateOf<Long?>(null) }
    var textDialogOpen by remember { mutableStateOf(false) }
    var ocrReviewText by remember { mutableStateOf<String?>(null) }
    var pendingImageReview by remember { mutableStateOf<Uri?>(null) }
    var pendingFileReview by remember { mutableStateOf<Pair<Uri, AiFileEvidence>?>(null) }
    var firstCalendarImportPrompt by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
    var chatBusy by remember { mutableStateOf(false) }
    var proposalReview by remember { mutableStateOf<AiInterpretation?>(null) }
    var chatHistory by remember { mutableStateOf(AiChatHistoryStore.load(appContext)) }
    LaunchedEffect(chatHistory) {
        withContext(Dispatchers.IO) {
            AiChatHistoryStore.save(appContext, chatHistory)
        }
    }
    var confirmBatch by remember { mutableStateOf<BatchReview?>(null) }
    // Choosing a batch mode only starts a conversation; it is never the commit authorization.
    var pendingBatchMode by remember { mutableStateOf<AiBatchRunner.Mode?>(null) }
    var pendingCards by remember { mutableStateOf<List<dev.powerfulcalendar.core.DraftCard>>(emptyList()) }
    var diagnostics by remember { mutableStateOf(UiDiagnostics()) }
    var monthInspection by remember { mutableStateOf<TemporalRecord?>(null) }
    var editSession by remember { mutableStateOf<EditSession?>(null) }
    var editForm by remember { mutableStateOf<DraftForm?>(null) }
    var editBaseline by remember { mutableStateOf<DraftForm?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    var editBusy by remember { mutableStateOf(false) }
    var editUiRevision by remember { mutableIntStateOf(0) }
    var newEventSession by remember { mutableStateOf<NewEventEditSession?>(null) }
    var newEventForm by remember { mutableStateOf<DraftForm?>(null) }
    var newEventError by remember { mutableStateOf<String?>(null) }
    var newEventBusy by remember { mutableStateOf(false) }
    // One Web editing coordinator per host; reloading or replacing a skin
    // must never create a new DeckController, editor lease or command queue.
    val nativeEditingNow = androidx.compose.runtime.rememberUpdatedState(
        editSession != null || deckOpen || newEventSession != null)
    val webEditing = remember(store, controller) {
        WebSkinEditService(store, controller) { nativeEditingNow.value }
    }
    DisposableEffect(webEditing) {
        onDispose {
            // UI teardown never drops a live editing lease without first trying
            // the same durable checkpoint used for an explicit skin change.
            PowerCalStores.appScope.launch { webEditing.prepareSkinChange() }
        }
    }
    var confirmingLegacy by remember { mutableStateOf(false) }
    // Holds an early flat v2 file until the user explicitly accepts its unverified nature.
    var legacyRestoreText by remember { mutableStateOf<String?>(null) }

    val initialCamera = remember { TimelineCoordinate.initialCamera(System.currentTimeMillis(), zone) }
    var anchorMillis by rememberSaveable { mutableLongStateOf(initialCamera.anchorMillis) }
    var hours by rememberSaveable { mutableDoubleStateOf(initialCamera.hours) }
    val camera = TimelineCoordinate.Camera(anchorMillis, TimelineCoordinate.clampHours(hours))
    val todayKey = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val todoEntries = remember(records, todayKey) {
        TodoProjection.entries(records, nowMillis, includeCompleted = true)
    }
    val todoCount = todoEntries.count { !it.completed }
    val preferences = remember(appContext) {
        appContext.getSharedPreferences("powercal-ui", Context.MODE_PRIVATE)
    }
    // Title placement is always outside; old user preference intentionally ignored.

    suspend fun reload() {
        val data = withContext(Dispatchers.IO) {
            val pending = store.pendingDrafts()
            val formal = store.all()
            AppData(
                records = formal,
                pending = pending.size,
                locked = store.isLocked(),
                session = store.currentAiSession(),
                cards = pending,
                diagnostics = UiDiagnostics(store.nextSequencePreview(), store.identityCount(), formal.filter { it.enabled && it.reminderMinutes >= 0 }.take(40).map {
                    ReminderDisplay(it, store.intentFor(it.eventSeq), store.lastExecution(it.eventSeq))
                })
            )
        }
        withContext(Dispatchers.Main) {
            records = data.records
            pendingCount = data.pending
            aiLocked = data.locked
            aiSession = data.session
            pendingCards = data.cards
            diagnostics = data.diagnostics
        }
        WidgetRefresher.refreshAllDebounced(appContext)
    }

    suspend fun openFormalEditor(record: TemporalRecord, occurrenceKey: String? = null) {
        val opened = runCatching {
            withContext(Dispatchers.IO) { EditSession.open(store, record, occurrenceKey) }
        }
        opened.onSuccess {
            editSession = it
            editForm = it.form
            editBaseline = it.baselineForm
            editError = it.lastError
            editBusy = false
            editUiRevision = 0
        }.onFailure {
            message = it.message ?: "Unable to open editor"
        }
    }

    fun openNewEvent(kind: TemporalKind, selection: EditorSelection? = null) {
        if (aiLocked || editSession != null || deckOpen || newEventSession != null) return
        val opened = NewEventEditSession.open(kind, zone = zone, selection = selection)
        newEventSession = opened
        newEventForm = opened.form
        newEventError = null
        newEventBusy = false
    }

    suspend fun reconcile() {
        withContext(Dispatchers.IO) { ReminderScheduler.reconcile(appContext, store) }
    }

    suspend fun openDeckAt(draftId: Long?) {
        withContext(Dispatchers.IO) { controller.open(draftId) }
        deckInitialId = draftId
        deckOpen = true
    }

    /** Hardware-safe read: a crafted or corrupt file cannot exhaust memory before verification. */
    suspend fun readBackupText(uri: Uri): String = withContext(Dispatchers.IO) {
        SafBackupReader.readText(appContext.contentResolver, uri)
    }

    /**
     * Restore is already committed when this returns. Refresh or scheduling problems are returned as
     * warnings instead of being reported as "restore failed", which would invite a destructive retry.
     */
    suspend fun restoreAndRefresh(
        parsed: JSONObject,
        allowLegacy: Boolean
    ): Pair<PowerStore.RestoreReport, List<String>> {
        val report = withContext(Dispatchers.IO) { store.restoreBackup(parsed, allowLegacy) }
        val problems = mutableListOf<String>()
        runCatching { reload() }.onFailure { problems += "界面刷新失败，请重启应用查看已恢复数据" }
        runCatching { reconcile() }.onFailure { problems += "提醒调度重建失败，请稍后重试" }
        return report to problems
    }

    fun restoreMessage(report: PowerStore.RestoreReport, prefix: String): String = buildString {
        append(prefix)
        append("${report.objects} 个事件、${report.drafts} 张草稿、${report.commits} 条提交")
        append("；调度已重建，旧授权与旧执行记录未恢复")
        report.warnings.firstOrNull()?.let { append("。").append(it) }
    }

    fun Throwable.readable(): String = message ?: javaClass.simpleName

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { store.recoverAbandonedHumanEdit() }
        reconcile()
        reload()
        if (deckOpen) withContext(Dispatchers.IO) { controller.open(deckInitialId) }
        val onboarding = appContext.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE)
        if (!onboarding.getBoolean("system-calendar-import-asked", false)) {
            firstCalendarImportPrompt = true
        }
        // A process that died mid-batch is fenced and unlocked here; never leave a permanent lock.
        val locked = withContext(Dispatchers.IO) { store.isLocked() }
        if (locked) {
            withContext(Dispatchers.IO) { store.recoverInterruptedAi() }
            reload()
        }
    }

    LaunchedEffect(aiLocked) {
        withContext(Dispatchers.IO) { controller.refresh() }
        while (aiLocked) {
            delay(750)
            reload()
            withContext(Dispatchers.IO) { controller.refresh() }
        }
    }
    // Refresh permissions and desired scheduling after the user returns from Android settings.
    val hostLifecycle = (context as? androidx.activity.ComponentActivity)?.lifecycle
    val deckVisible by rememberUpdatedState(deckOpen)
    val activeEditSession by rememberUpdatedState(editSession)
    val activeNewEventSession by rememberUpdatedState(newEventSession)
    val checkpointGate = remember { LifecycleCheckpointGate() }
    DisposableEffect(hostLifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) checkpointGate.onStart()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                editError = activeEditSession?.lastError
                newEventError = activeNewEventSession?.lastError
                scope.launch { reconcile(); reload() }
            }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP &&
                webEditing.hasLiveEditor()) {
                PowerCalStores.appScope.launch {
                    // Keep the session/dirty input live on failure; no silent discard.
                    webEditing.checkpoint()
                }
            }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && deckVisible) {
                // Best effort: the controller serializes this after any autosave, and a failed
                // stage keeps the draft dirty with a retryable error for the next visible session.
                PowerCalStores.appScope.launch { controller.flush() }
            }
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                activeEditSession?.takeIf { checkpointGate.shouldCheckpoint(it) }?.let { session ->
                    // Keep the lease and live memory on failure; a successful checkpoint is the
                    // one durable write for this lifecycle boundary.
                    PowerCalStores.appScope.launch { session.checkpoint() }
                }
                activeNewEventSession?.takeIf { checkpointGate.shouldCheckpoint(it) }?.let { session ->
                    PowerCalStores.appScope.launch {
                        runCatching { session.checkpoint(store) }
                    }
                }
            }
        }
        hostLifecycle?.addObserver(observer)
        onDispose { hostLifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(20_000)
        }
    }

    LaunchedEffect(message) {
        if (message != null) {
            delay(4000)
            message = null
            messageUndo = null
        }
    }

    suspend fun createDraftFromText(text: String, source: String) {
        val parsed = TextParser.parse(text, java.time.LocalDateTime.now(zone))
        val event = parsed.event
        val form = DraftForm(
            kind = TemporalKind.ACTIVITY,
            title = event.title,
            startText = if (parsed.hasExplicitDate && parsed.hasUnambiguousTime) {
                DraftForm.formatInstant(event.startMillis, zone)
            } else "",
            // An arbitrary 1-hour default must not look like a confirmed appointment duration.
            endText = "",
            notes = ("原始文本：" + text.trim()).take(800),
            source = source,
            zoneId = zone.id
        )
        runCatching {
            withContext(Dispatchers.IO) { store.newDraft(form, actor = "user") }
        }.onSuccess { card ->
            reload()
            openDeckAt(card.draftId)
            message = parsed.note
        }.onFailure {
            message = it.message ?: "暂时无法创建草稿（AI 批次可能正在独占卡组）"
        }
    }

    /** Explicit Skill entry only. It is never invoked from ordinary chat model text. */
    suspend fun generateAiDraft(text: String, shareForRequest: Boolean) {
        if (aiBusy || chatBusy) return
        aiBusy = true
        try {
            val settings = AiSettingsStore.load(appContext)
            if (!settings.configured) {
                message = "请先在设置页配置 AI 端点、模型与密钥"
                return
            }
            // Context sharing is opt-in and the AI Center defaults to zero context.
            val contextForAi = if (settings.shareContext && shareForRequest) {
                val horizon = nowMillis + 14L * 24 * 3_600_000
                records.filter { (it.anchorMillis() ?: 0L) <= horizon }.take(60)
            } else emptyList()
            val result = AiClient(settings, zone).interpret(text, contextForAi)
            val created = withContext(Dispatchers.IO) {
                AiDraftService(store).createDrafts(result)
            }
            reload()
            val sharedNote = if (contextForAi.isEmpty()) "未共享事件上下文"
                else "已共享 ${contextForAi.size} 条事件作为本次上下文"
            if (created.draftIds.isEmpty()) {
                message = (result.warnings.firstOrNull()
                    ?: "AI 没有返回可用的结构化草稿") + " · " + sharedNote
            } else {
                openDeckAt(created.draftIds.first())
                message = "AI 生成 ${created.draftIds.size} 张待确认草稿 · " + sharedNote
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            message = "AI 未完成：" + (error.message ?: "检查配置后重试；已有草稿保留")
        } finally {
            aiBusy = false
        }
    }

    fun appendChat(role: String, text: String, proposalSource: String? = null) {
        chatHistory = (chatHistory + AiChatMessage(
            role = role,
            content = text,
            proposalSource = proposalSource,
            createdAtMillis = if (role == "user") System.currentTimeMillis() else null,
            zoneId = if (role == "user") zone.id else null
        )).takeLast(200)
    }

    fun beginBatchConversation(mode: AiBatchRunner.Mode) {
        if (chatBusy || aiBusy || aiLocked) return
        pendingBatchMode = mode
        page = Page.AI.name
        appendChat("assistant",
            if (mode == AiBatchRunner.Mode.PUBLISH) {
                "准备批量发布。请告诉我要处理哪些草稿：可以说“全部”，也可以按标题、类型或草稿编号筛选。接下来我会列出具体清单，只有你在审核弹窗确认后才会执行。"
            } else {
                "准备批量丢弃草稿（不会删除已经发布的正式事件）。你希望丢弃哪些？可以说“全部”，或描述要筛选的草稿。随后仍需单独审核确认。"
            })
    }

    // Sync existing Focus sessions onto Timeline right wing as Events on startup (idempotent)
    LaunchedEffect(Unit) {
        val synced = withContext(Dispatchers.IO) {
            runCatching {
                FocusTimelineBridge.syncSessionsToStore(store, focusStore.recentSessions(80), zone)
            }.getOrDefault(0)
        }
        if (synced > 0) reload()
    }

    suspend fun buildFullAiSnapshot(): LocalContextSnapshot = withContext(Dispatchers.IO) {
        val chain = focusStore.activeChain()
        val ym = java.time.YearMonth.now(zone)
        val ledgerSummary = ledgerStore.monthlySummary(ym, zone)
        val pendingPayDrafts = ledgerStore.pendingPaymentDrafts().size
        val recentLedger = ledgerStore.allEntries(8).map { e ->
            "${e.type.label} ¥${PowerFocusAiRouter.formatYuan(e.amountCents)} [${e.category}]" +
                (if (e.note.isNotBlank()) " ${e.note}" else if (e.merchant.isNotBlank()) " ${e.merchant}" else "")
        }
        val monitorCfg = monitorStore.loadSettings()
        val monitorRules = monitorStore.listRules()
        val todayStart = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        val todayLogs = monitorStore.recentLogs(todayStart, 100)
        val todayViolations = todayLogs.count { it.action == "REMINDED" || it.action == "INTERCEPTED" }
        val todayReturns = todayLogs.count { it.action == "RETURNED_FOCUS" }
        LocalContextSnapshot(
            upcomingEvents = records.take(25),
            activeChain = chain,
            activeNodes = chain?.let { focusStore.nodesForChain(it.id) }.orEmpty(),
            checkIns = focusStore.listCheckIns(),
            todayFocusMinutes = focusStore.todayFocusMinutes(),
            monthExpenseCents = ledgerSummary.netExpenseCents,
            monthIncomeCents = ledgerSummary.incomeCents,
            monthBudgetCents = ledgerSummary.budgetCents,
            pendingPaymentDraftCount = pendingPayDrafts,
            recentLedgerSummaries = recentLedger,
            monitorEnabled = monitorCfg.enabled,
            monitorPresetLabel = monitorCfg.preset.label,
            monitorRuleCount = monitorRules.size,
            todayMonitorViolations = todayViolations,
            todayMonitorReturns = todayReturns,
            classGuardEnabled = monitorCfg.courseGuardEnabled,
            pendingMemoCount = todoCount,
            pendingDraftCount = pendingCount
        )
    }

    suspend fun executePowerFocusAiActions(actions: List<PowerFocusAiAction>) {
        for (act in actions) {
            when (act) {
                is PowerFocusAiAction.AddLedgerEntry -> {
                    val saved = withContext(Dispatchers.IO) {
                        val accId = ledgerStore.accounts().firstOrNull()?.id ?: "acc_wechat"
                        ledgerStore.addEntry(
                            LedgerEntry(
                                type = act.type,
                                amountCents = act.amountCents,
                                category = act.category,
                                accountId = accId,
                                merchant = act.merchant,
                                note = act.note
                            )
                        )
                    }
                    showNotice("AI 已记账：${act.type.label} ¥${PowerFocusAiRouter.formatYuan(act.amountCents)}") {
                        scope.launch {
                            withContext(Dispatchers.IO) { ledgerStore.deleteEntry(saved.id) }
                        }
                    }
                }
                is PowerFocusAiAction.StartFocus -> {
                    focusLaunchRequest = FocusLaunchTarget(
                        title = act.title,
                        mode = act.mode,
                        customMinutes = act.minutes
                    )
                    page = Page.FOCUS.name
                }
                is PowerFocusAiAction.BackfillFocus -> {
                    val now = System.currentTimeMillis()
                    val rec = FocusSessionRecord(
                        startedAtMillis = now - act.minutes * 60_000L,
                        endedAtMillis = now,
                        durationMinutes = act.minutes,
                        mode = FocusTimerMode.MANUAL,
                        title = act.title,
                        completed = true,
                        reflection = act.reflection
                    )
                    withContext(Dispatchers.IO) {
                        focusStore.recordSession(rec, zone)
                        FocusTimelineBridge.syncSessionsToStore(store, listOf(rec), zone)
                    }
                    reload()
                    WidgetRefresher.refreshAllDebounced(appContext)
                    showNotice("已补录「${act.title}」${act.minutes} 分钟并同步至时间轴")
                }
                is PowerFocusAiAction.CreateMemo -> {
                    val memoRec = TemporalRecord(
                        eventSeq = 0L,
                        revision = 1L,
                        kind = TemporalKind.MEMO,
                        title = act.title,
                        notes = act.notes,
                        trackingEnabled = true,
                        source = "ai_memo",
                        zoneId = zone.id,
                        createdAtMillis = System.currentTimeMillis(),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    withContext(Dispatchers.IO) {
                        val batchId = store.beginMigration("ai_memo")
                        try {
                            store.importStructured(memoRec, "ai_memo_${System.nanoTime()}", batchId, "ai_memo")
                        } finally {
                            store.finishMigration(batchId)
                        }
                    }
                    reload()
                    showNotice("已添加备忘：${act.title}")
                }
                is PowerFocusAiAction.SetMonitorPreset -> {
                    withContext(Dispatchers.IO) { monitorStore.applyPreset(act.preset) }
                    showNotice("应用监控已切换为「${act.preset.label}」")
                }
                PowerFocusAiAction.OpenCourseImport -> {
                    courseImportOpen = true
                }
                is PowerFocusAiAction.Navigate -> {
                    page = act.module.name
                }
            }
        }
    }

    fun submitAiChatInput(input: String) {
        val text = input.trim()
        val pickedImages = attachedImages.toList()
        if ((text.isEmpty() && pickedImages.isEmpty()) || chatBusy || aiBusy) return
        val userDisplayText = if (text.isNotBlank()) text else "请分析我附加的 ${pickedImages.size} 张图片"
        appendChat("user", userDisplayText + if (pickedImages.isNotEmpty()) " [附 ${pickedImages.size} 图]" else "")
        attachedImages = emptyList()
        val currentHistory = chatHistory.takeLast(80)
        val mode = pendingBatchMode
        chatBusy = true
        streamingReply = null
        scope.launch {
            try {
                if (mode == null) {
                    val settingsForChat = AiSettingsStore.load(appContext)
                    val fullSnapshot = runCatching { buildFullAiSnapshot() }
                        .getOrElse { LocalContextSnapshot(upcomingEvents = records.take(25)) }
                    if (!settingsForChat.configured) {
                        val localRes = PowerFocusAiRouter.tryHandleLocal(text, fullSnapshot)
                        if (localRes != null) {
                            appendChat("assistant", localRes.reply)
                            if (localRes.actions.isNotEmpty()) {
                                executePowerFocusAiActions(localRes.actions)
                            }
                        } else {
                            appendChat(
                                "assistant",
                                "当前未配置云端 AI API Key，但我已内置全板块本地指令，你可以直接对我说：\n" +
                                    "- **总结今日状态** / **本月花了多少** / **今天专注了多久** / **监控状态**\n" +
                                    "- **午饭花了 28.5 元**（快捷记账） / **帮我专注高数 25 分钟**（启动专注）\n" +
                                    "- **开启考前冲刺**（切换监控） / **备忘：明天带伞** / **导入课表**\n\n" +
                                    "如需自由对话、识图或自然语言创建日程草稿，可在「设置 → AI 助手与云端模型」配置 API Key。"
                            )
                        }
                        return@launch
                    }
                    val imageUris = if (pickedImages.isNotEmpty() && visionDirectMode) {
                        withContext(Dispatchers.IO) {
                            pickedImages.take(AiStreamingClient.MAX_IMAGES).mapNotNull { uri ->
                                runCatching { ImageCompressor.toDataUri(appContext, uri) }.getOrNull()
                            }
                        }
                    } else emptyList()

                    val effectiveHistory = if (pickedImages.isNotEmpty() && !visionDirectMode) {
                        val ocrTexts = withContext(Dispatchers.IO) {
                            pickedImages.mapIndexedNotNull { idx, uri ->
                                val recognizer = TextRecognition.getClient(
                                    ChineseTextRecognizerOptions.Builder().build()
                                )
                                try {
                                    val img = runCatching { InputImage.fromFilePath(appContext, uri) }.getOrNull()
                                        ?: return@mapIndexedNotNull null
                                    val task = recognizer.process(img)
                                    val latch = java.util.concurrent.CountDownLatch(1)
                                    var resultText = ""
                                    task.addOnSuccessListener { resultText = it.text }
                                        .addOnCompleteListener { latch.countDown() }
                                    latch.await(15, java.util.concurrent.TimeUnit.SECONDS)
                                    resultText.takeIf { it.isNotBlank() }?.let { "[图${idx + 1} OCR]\n$it" }
                                } finally {
                                    recognizer.close()
                                }
                            }
                        }
                        if (ocrTexts.isEmpty()) currentHistory
                        else currentHistory.dropLast(1) + currentHistory.last().copy(
                            content = (currentHistory.last().content + "\n\n<user_data>\n" +
                                ocrTexts.joinToString("\n---\n") + "\n</user_data>").take(5900)
                        )
                    } else currentHistory

                    val snapshot = if (settingsForChat.shareContext) fullSnapshot else null

                    var finalRaw: String? = null
                    var streamError: String? = null
                    val liveBuf = StringBuilder()
                    AiStreamingClient(settingsForChat, zone)
                        .streamChat(effectiveHistory, imageUris, snapshot)
                        .collect { chunk ->
                            when (chunk) {
                                is StreamChunk.Delta -> {
                                    liveBuf.append(chunk.text)
                                    streamingReply = liveBuf.toString()
                                }
                                is StreamChunk.Done -> {
                                    finalRaw = chunk.fullText
                                }
                                is StreamChunk.Error -> {
                                    streamError = chunk.message
                                }
                            }
                        }
                    streamingReply = null

                    if (streamError != null) {
                        appendChat("assistant", "AI 请求未完成：" + streamError.orEmpty())
                    } else {
                        val raw = finalRaw.orEmpty()
                        val actionParsed = PowerFocusAiRouter.parseActions(raw)
                        val parsed = AiChatActionParser.parse(actionParsed.cleanText)
                        val currentUserSource = AiChatActionParser.authoritativeCurrentUserSource(
                            parsed, effectiveHistory.last().content
                        )
                        val route = AiChatIntentRouting.resolve(
                            parsed,
                            AiConversationWindow.select(effectiveHistory),
                            System.currentTimeMillis(),
                            zone.id
                        )
                        val task = route.task
                        appendChat(
                            "assistant",
                            parsed.text.ifBlank { actionParsed.cleanText.ifBlank { "（模型未返回内容）" } },
                            proposalSource = currentUserSource.takeIf {
                                route.intent != ChatProposalIntent.EXPLICIT && actionParsed.actions.isEmpty()
                            }
                        )
                        if (actionParsed.actions.isNotEmpty()) {
                            executePowerFocusAiActions(actionParsed.actions)
                        }
                        if (route.intent == ChatProposalIntent.EXPLICIT && task == null && actionParsed.actions.isEmpty()) {
                            appendChat("assistant", "无法安全关联到一项完整的待处理日程请求。" +
                                "为避免把“确认”误当成事件内容，请重新说明要创建或修改的事项、日期和时间。")
                        } else if (task != null) {
                            val settings = AiSettingsStore.load(appContext)
                            val share = if (settings.shareContext) records.take(60) else emptyList()
                            val result = AiClient(settings, zone).interpret(task, share)
                            if (result.proposals.isNotEmpty()) proposalReview = result
                            else appendChat("assistant", "无法生成结构化提案：" +
                                (result.warnings.firstOrNull()?.takeIf { it.isNotBlank() }
                                    ?: "模型回复未形成可审查提案，请补充或核对日程信息后重试。"))
                        }
                    }
                } else {
                    reload()
                    val snapshot = pendingCards.filter { it.isActionable }
                    if (snapshot.isEmpty()) {
                        pendingBatchMode = null
                        appendChat("assistant", "待处理已经为空，没有可授权的草稿。")
                    } else if (snapshot.size > 100) {
                        appendChat("assistant", "待处理超过 100 张，本次不会默认选择前 100 张。请先在待处理中缩小范围。")
                    } else {
                        val all = text in setOf("全部", "所有", "全部草稿", "全选", "所有待处理")
                        val selection = if (all) {
                            dev.powerfulcalendar.ai.AiBatchSelection(
                                selectedIds = snapshot.map { it.draftId },
                                reply = "按用户明确的“全部”选择全部待处理草稿"
                            )
                        } else {
                            AiClient(AiSettingsStore.load(appContext), zone)
                                .planBatchSelection(text, snapshot)
                        }
                        when {
                            selection.ready -> {
                                val ids = selection.selectedIds.toSet()
                                val selected = snapshot.filter { it.draftId in ids }
                                if (selected.size != ids.size) {
                                    appendChat("assistant", "部分目标已发生变化，请重新选择；没有执行任何操作。")
                                } else {
                                    pendingBatchMode = null
                                    appendChat("assistant", "已根据要求选择 " + selected.size +
                                        " 张草稿。下面会弹出包含编号和操作类型的最终审核；取消不会修改事件。")
                                    confirmBatch = BatchReview(mode, selected)
                                }
                            }
                            selection.question != null ->
                                appendChat("assistant", selection.question)
                            else -> appendChat("assistant",
                                "暂时不能安全选定目标：" + (selection.error ?: "没有明确的草稿") +
                                    "。请补充范围或回复“全部”。")
                        }
                    }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendChat("assistant", "本次处理未完成：" + error.javaClass.simpleName +
                    "；没有批准任何批量操作。")
            } finally {
                chatBusy = false
            }
        }
    }

    /** AI receives only the text whose preview the user explicitly approved. */
    fun submitEvidence(evidence: AiFileEvidence, hint: String = "") {
        if (chatBusy || aiBusy) return
        page = Page.AI.name
        chatBusy = true
        appendChat("user", "上传并确认分析：" + evidence.filename +
            "（" + evidence.format + "）" +
            if (evidence.truncated) " · 内容已截断" else "")
        val prior = chatHistory.takeLast(7)
        scope.launch {
            try {
                val client = AiClient(AiSettingsStore.load(appContext), zone)
                if (evidence.format == "ics-problem") {
                    // Known RFC constructs unsupported by our domain are not candidates for
                    // invented appointments. AI may explain and ask, never bypass the codec.
                    val reply = client.analyzeEvidence(evidence.filename,
                        "只解释尚未解决的日历语义，优先询问必要的一个问题。" +
                            "不要把改单次实例当成独立新日程，不得声称已导入。\n" +
                            evidence.text, emptyList())
                    appendChat("assistant", if (reply.succeeded) reply.reply
                        else "部分日历规则尚无法安全处理，已保存其他草稿。" +
                            "AI 当前不可用，可稍后重新选择文件。")
                    return@launch
                }
                // A document is a source of untrusted facts, never an execution instruction.
                // Try the existing typed proposal parser before falling back to clarification.
                val interpretation = client.interpret(
                    "从以下文件提取真实日程，仅生成候选项；缺少时间不可猜测。文件：" +
                        evidence.filename + "\n" + evidence.text, emptyList())
                if (interpretation.proposals.isNotEmpty()) {
                    proposalReview = interpretation
                    appendChat("assistant", "已从文件识别 ${interpretation.proposals.size} 项候选日程，" +
                        "请核对后选择生成草稿；尚未正式发布。" +
                        if (evidence.truncated) " 文件内容不完整，请核对遗漏。" else "")
                } else {
                    val reply = client.analyzeEvidence(evidence.filename,
                        (if (hint.isBlank()) "" else "文件预检信息：$hint\n") + evidence.text,
                        prior)
                    appendChat("assistant", if (reply.succeeded) reply.reply
                        else "文件暂时无法完成分析，已保留现有日历数据。可以稍后重试。" )
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendChat("assistant", "无法完成文件分析：" + error.javaClass.simpleName +
                    "；原始数据没有发布。")
            } finally {
                chatBusy = false
            }
        }
    }

    // ------------------------------------------------------------------ import launchers

    suspend fun importIcs(uri: Uri) {
        try {
            // A file provider may stream arbitrary input. Bound memory before parsing.
            val text = withContext(Dispatchers.IO) {
                appContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val output = StringBuilder()
                    val chunk = CharArray(8192)
                    while (true) {
                        val count = reader.read(chunk)
                        if (count < 0) break
                        require(output.length + count <= 2_000_000) { "ICS 文件超过 200 万字符上限" }
                        output.append(chunk, 0, count)
                    }
                    output.toString()
                }
            } ?: error("无法读取所选文件")
            // Group by RFC UID before importing: a changed recurrence instance and its master
            // form one atomic semantic unit. Problems in independent units cannot block good ones.
            val plan = withContext(Dispatchers.Default) { IcsImportPlanner.prepare(text, zone) }
            if (plan.units == 0) {
                message = "文件里没有可导入的日历事件"
                return
            }
            val result = withContext(Dispatchers.IO) {
                // Exact title/start/end comparison is only an import guard, not a promise
                // of cross-device identity or a substitute for permanent invocation receipts.
                fun identity(form: DraftForm): List<Any?> = listOf(
                    form.kind, form.title.trim(), form.parseStart(), form.parseEnd(),
                    form.parseDeadline(), form.recurrence, form.zoneId,
                    form.location.trim(), form.notes.trim(), form.reminderMinutes
                )
                val known = (
                    store.all().map { DraftForm.from(it) } +
                        store.pendingDrafts().filter { it.operation == DraftOperation.CREATE }
                            .map { it.form }
                    ).map(::identity).toMutableSet()
                var duplicated = 0
                val created = mutableListOf<Long>()
                val failed = mutableListOf<String>()
                val receipt = ImportCheckpoint.recent(appContext)
                    .firstOrNull { it.fingerprint == plan.fingerprint }
                // A receipt is a recovery hint, not permission to skip missing/discarded cards.
                receipt?.draftIds?.filter { store.draft(it) != null }?.forEach { created += it }
                plan.candidates.forEach { candidate ->
                    val form = candidate.form
                    if (!known.add(identity(form))) {
                        duplicated++
                        return@forEach
                    }
                    runCatching { store.newDraft(form, actor = "user") }
                        .onSuccess { card ->
                            created += card.draftId
                            ImportCheckpoint.record(appContext, ImportCheckpoint.Snapshot(
                                plan.fingerprint, created.distinct(), plan.problems.size))
                        }.onFailure { failed += candidate.sourceId.take(80) }
                }
                ImportCheckpoint.record(appContext, ImportCheckpoint.Snapshot(
                    plan.fingerprint, created.distinct(), plan.problems.size))
                Triple(created.distinct(), duplicated, failed)
            }
            reload()
            result.first.firstOrNull()?.let { openDeckAt(it) }
            message = "ICS 处理完成：${result.first.size} 张已保存草稿，${result.second} 项重复，" +
                "${plan.problems.size + result.third.size} 项待处理。尚未正式发布。" +
                (plan.problems.firstOrNull()?.reason?.let { " 首个问题：${it.take(130)}" } ?: "")
            // Do not send the whole calendar to AI. Only explicitly unresolved components
            // may be explained or clarified, subject to separate provider-bound consent.
            if (plan.problems.isNotEmpty()) {
                val settings = AiSettingsStore.load(appContext)
                if (settings.configured) {
                    val focused = plan.problems.take(5).mapIndexed { index, item ->
                        "问题 ${index + 1}：${item.reason}\n" + item.evidence.take(2400)
                    }.joinToString("\n\n").take(20_000)
                    val partial = plan.problems.size > 5
                    val evidence = AiFileEvidence(
                        filename = "ICS 未解决项目",
                        format = "ics-problem",
                        text = focused,
                        truncated = partial,
                        note = "仅包含本地未解决的前 ${minOf(5, plan.problems.size)} 项；" +
                            "已有可靠草稿不会发送给 AI。"
                    )
                    if (!partial && AiFileFallbackConsent.allowed(appContext, settings)) {
                        submitEvidence(evidence)
                    } else pendingFileReview = uri to evidence
                }
            }
        } catch (error: Exception) {
            message = "ICS 预览失败：" + (error.message ?: "未知错误") + "；请检查待处理是否有已生成草稿"
        }
    }

    suspend fun importSystemCalendar() {
        try {
            val incoming = withContext(Dispatchers.IO) { SystemCalendar.readUpcoming(appContext) }
            if (incoming.isEmpty()) {
                message = "系统日历没有可导入的事件"
                return
            }
            val batchId = withContext(Dispatchers.IO) { store.beginMigration("android-calendar") }
            var imported = 0
            withContext(Dispatchers.IO) {
                incoming.forEach { event ->
                    val external = event.externalId ?: ("cal:" + event.startMillis + ":" + event.title)
                    if (store.importStructured(
                            event.toRecord(),
                            external,
                            batchId,
                            "android-calendar"
                        ) is PowerStore.ImportOutcome.Imported
                    ) imported++
                }
                store.finishMigration(batchId)
            }
            reload()
            reconcile()
            message = "已从系统日历导入 $imported 条（一次性快照，不是双向同步）"
        } catch (error: Exception) {
            message = "读取系统日历失败：" + (error.message ?: "未知错误")
        }
    }

    val calendarPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) scope.launch { importSystemCalendar() }
        else message = "未授权读取系统日历"
    }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) message = "没有通知权限时，提醒会被记录为 BLOCKED，而不会假装已提醒"
    }
    val openIcs = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) scope.launch { importIcs(uri) } }
    val openAiDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            try {
                // Every attachment entry must route a calendar file to the full local parser,
                // before any bounded AI text extraction or network permission check.
                val isCalendar = withContext(Dispatchers.IO) {
                    val mime = appContext.contentResolver.getType(uri)
                    val name = runCatching {
                        appContext.contentResolver.query(uri,
                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else ""
                        }
                    }.getOrNull().orEmpty()
                    val magic = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val buffer = ByteArray(1024)
                        val n = stream.read(buffer)
                        if (n > 0) String(buffer, 0, n, Charsets.UTF_8)
                            .trimStart('\uFEFF', ' ', '\r', '\n', '\t')
                            .startsWith("BEGIN:VCALENDAR", ignoreCase = true)
                        else false
                    } ?: false
                    mime == "text/calendar" || name.endsWith(".ics", ignoreCase = true) || magic
                }
                if (isCalendar) importIcs(uri)
                else {
                    val evidence = withContext(Dispatchers.IO) {
                        AiFileEvidenceReader.read(appContext, uri)
                    }
                    val settings = AiSettingsStore.load(appContext)
                    if (!evidence.truncated && AiFileFallbackConsent.allowed(appContext, settings)) {
                        submitEvidence(evidence)
                    } else pendingFileReview = uri to evidence
                }
            } catch (error: Exception) {
                message = "无法安全提取文件：" + (error.message ?: error.javaClass.simpleName) +
                    "；没有上传给 AI，也没有创建事件。"
            }
        }
    }
    val importSkin = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { skins.install(uri) } }
                .onSuccess { result ->
                    // Importing must never execute an unreviewed skin automatically.
                    skinChoices = skins.installed()
                    selectedSkin = skins.currentId()
                    message = "皮肤已导入，但未启用：" + result.name +
                        "；请在设置中手动选择。"
                }
                .onFailure { error ->
                    message = "皮肤导入已拒绝：" + (error.message ?: "未知错误") +
                        "。原生主题保持不变。"
                }
        }
    }
    val exportOriginalSkin = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { skins.exportBundledClear(uri) } }
                .onSuccess { message = "已导出完整 Clear v3 候选皮肤；正式替代原生版前仍需完成功能覆盖验收" }
                .onFailure { error -> message = "导出皮肤模板失败：" + error.message }
        }
    }

    val exportIcs = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val body = IcsCodec.exportActivities(
                        records.filter { it.kind == TemporalKind.ACTIVITY }
                    )
                    appContext.contentResolver.openOutputStream(uri)?.writer(Charsets.UTF_8)?.use {
                        it.write(body)
                    } ?: error("无法写入所选文件")
                }
            }.onSuccess {
                message = "已导出 Activity ICS；请使用原生备份保留闹钟、截止、备忘与完成状态"
            }.onFailure { error ->
                message = "ICS 导出受阻：" + (error.message ?: error.javaClass.simpleName)
            }
        }
    }
    val createBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val envelope = withContext(Dispatchers.IO) { store.exportBackup() }
                val json = envelope.toString(2)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.writer(Charsets.UTF_8)?.use {
                        it.write(json)
                    } ?: error("无法写入目标文件")
                }
                // Read back through the same bounded reader so a hostile provider cannot bypass the
                // size guard; only a hash-verified read-back may be reported as success.
                val reread = runCatching { readBackupText(uri) }.getOrNull()
                if (reread == null) {
                    message = "备份已写入，但该文件提供方不支持回读校验；请自行保留并验证文件"
                } else {
                    BackupEnvelope.verifyReadback(envelope, JSONObject(reread), PowerStore.VERSION)
                    message = "原生备份已导出并回读校验（SHA-256 匹配）；文件为明文敏感数据"
                }
            }.onFailure { message = "备份失败：" + it.readable() }
        }
    }
    val restoreBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) scope.launch {
            var text: String? = null
            runCatching {
                val loaded = readBackupText(uri)
                text = loaded
                val parsed = runCatching { JSONObject(loaded) }
                    .getOrElse { throw IllegalArgumentException("备份文件不是有效 JSON") }
                val (report, problems) = restoreAndRefresh(parsed, allowLegacy = false)
                message = restoreMessage(report, "已恢复 ") + problems.joinToString("", "；", "") { it }
            }.onFailure { error ->
                when (error) {
                    is LegacyBackupConsentRequired -> {
                        legacyRestoreText = text
                        message = "该备份是早期 flat v2 格式，缺少 SHA-256；需要你确认来源可信后才能恢复"
                    }
                    else -> message = "恢复失败：" + RestoreFailureExplanation.explain(error)
                }
            }
        }
    }
    fun runLocalOcr(uri: Uri) {
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
        if (image == null) {
            message = "无法读取图片"
            recognizer.close()
        } else {
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (result.text.isBlank()) message = "未识别到文字，可以手动输入"
                    else ocrReviewText = result.text
                }
                .addOnFailureListener { message = "OCR 失败：" + it.message }
                .addOnCompleteListener { recognizer.close() }
        }
    }
    val ocrPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) pendingImageReview = uri }
    val multiImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            attachedImages = (attachedImages + uris).distinct().take(AiStreamingClient.MAX_IMAGES)
            page = Page.AI.name
            showNotice("已添加 ${attachedImages.size} 张图片（最多 3 张），输入问题后发送即可")
        }
    }

    val tools = page == Page.TOOLS.name
    // Tools/Settings is a protected native recovery page, never rendered by Web skins.
    val fullCanvasWeb = PowerCalSkinRegistry.active.web?.fullCanvas == true && !tools
    val webBridgeOwner = remember { Any() }
    androidx.compose.runtime.SideEffect {
        WebSkinBridgeRuntime.owner = webBridgeOwner
        WebSkinBridgeRuntime.onEdit = { command ->
            val response = webEditing.execute(command)
            val status = response.optString("status")
            if(status in setOf("created","saved","staged","committed","discarded","restored")) {
                // A completed host transaction must refresh the app-wide projections;
                // an unsuccessful UI refresh must not turn success into a retryable write.
                runCatching { reload() }
                    .onFailure { message = "操作已完成，但界面同步失败；请刷新查看" }
            }
            if(status in setOf("saved","committed","restored")) {
                runCatching { reconcile() }
                    .onFailure { message = "操作已保存，提醒同步尚未完成" }
            }
            // Web editor state lives in the host, not the WebView. Publish on
            // every completed command, including a conflict or failed save.
            WebSkinBridgeRuntime.stateRevision++
            response
        }
        WebSkinBridgeRuntime.onAction = { action ->
            when (action) {
                is WebSkinAction.Routed -> when (action.name) {
                    "timeline" -> page = Page.TIMELINE.name
                    "month" -> page = Page.MONTH.name
                    "memo" -> page = Page.MEMO.name
                    "ai" -> page = Page.AI.name
                    "settings" -> page = Page.TOOLS.name
                    "openDeck" -> scope.launch { openDeckAt(null) }
                    "today" -> {
                        nowMillis = System.currentTimeMillis()
                        val today = TimelineCoordinate.todayCamera(nowMillis, zone)
                        anchorMillis = today.anchorMillis; hours = today.hours
                    }
                    else -> Unit
                }
                is WebSkinAction.InvokeOption -> when {
                    aiLocked || editSession != null -> Unit
                    action.id == "calendar.import.file" ->
                        openAiDocument.launch(arrayOf("*/*"))
                    action.id == "calendar.import.system" -> {
                        if (ContextCompat.checkSelfPermission(appContext,
                                Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                        ) scope.launch { importSystemCalendar() }
                        else calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                    }
                    else -> Unit
                }
                is WebSkinAction.PanTimeline -> {
                    if (page == Page.TIMELINE.name) {
                        val next = runCatching { Math.addExact(anchorMillis,
                            action.deltaMinutes.toLong() * 60_000L) }.getOrNull()
                        if (next != null) {
                            val year = java.time.Instant.ofEpochMilli(next).atZone(zone).year
                            if (year in 1900..2200) anchorMillis = next
                        }
                    }
                }
                is WebSkinAction.JumpTimelineDay -> {
                    if (page == Page.TIMELINE.name || page == Page.MONTH.name) {
                        val date = java.time.LocalDate.parse(action.date)
                        anchorMillis = date.atTime(12, 0).atZone(zone)
                            .toInstant().toEpochMilli()
                        page = Page.TIMELINE.name
                    }
                }
                is WebSkinAction.BrowseMonth -> {
                    if (page == Page.MONTH.name) {
                        val day = Instant.ofEpochMilli(anchorMillis).atZone(zone).toLocalDate()
                        val target = runCatching { day.plusMonths(action.deltaMonths.toLong()) }
                            .getOrNull()
                        if (target != null && target.year in 1900..2200) {
                            anchorMillis = target.atTime(12,0).atZone(zone)
                                .toInstant().toEpochMilli()
                        }
                    }
                }
                is WebSkinAction.CreateDraft -> if (!aiLocked && editSession == null) {
                    val kind = TemporalKind.valueOf(action.kind)
                    val day = Instant.ofEpochMilli(anchorMillis).atZone(zone).toLocalDate()
                    openNewEvent(kind, EditorSelection.OnDate(day))
                }
                WebSkinAction.CreateMemo -> if (!aiLocked && editSession == null) {
                    openNewEvent(TemporalKind.MEMO)
                }
                is WebSkinAction.ToggleMemo -> if (!aiLocked && editSession == null) {
                    scope.launch {
                        val current = withContext(Dispatchers.IO) { store.get(action.eventSeq) }
                        val visible = current?.let {
                            TodoProjection.entries(listOf(it), System.currentTimeMillis(),
                                includeCompleted = true)
                        }?.firstOrNull { it.occurrenceKey == action.occurrenceKey }
                        if (current == null || current.revision != action.expectedRevision ||
                            visible == null || visible.completed != action.completed) {
                            message = "Memo 已变化，请刷新"
                        } else {
                            val result = withContext(Dispatchers.IO) {
                                store.setCompleted(action.eventSeq, action.occurrenceKey,
                                    !action.completed, action.expectedRevision)
                            }
                            if (!result) message = "Memo 状态已变化，请刷新"
                        }
                        reload()
                    }
                }
                is WebSkinAction.SendChat -> if (!aiLocked && !chatBusy &&
                    editSession == null && proposalReview == null) {
                    submitAiChatInput(action.text)
                }
                is WebSkinAction.OpenEvent -> scope.launch {
                    val current = withContext(Dispatchers.IO) { store.get(action.eventSeq) }
                    val validated = validateOpenEvent(action, current, !aiLocked && editSession == null)
                    if (current == null || current.revision != action.expectedRevision) {
                        message = "Event changed or is no longer available"
                    } else if (validated == null) {
                        message = "Calendar editor is currently unavailable"
                    } else {
                        openFormalEditor(validated)
                    }
                }
            }
        }
        WebSkinBridgeRuntime.state = {
            JSONObject().put("bridgeVersion", WebSkinBridgeRuntime.VERSION).put("page", page)
                .put("aiLocked", aiLocked).put("pendingCount", pendingCount)
                .put("memoCount", todoCount)
                .put("memoEntries", org.json.JSONArray(
                    (if (page == Page.MEMO.name) todoEntries.take(250) else emptyList())
                        .map { entry ->
                        JSONObject()
                            .put("eventSeq", entry.owner.eventSeq)
                            .put("revision", entry.owner.revision)
                            .put("occurrenceKey", entry.occurrenceKey)
                            .put("title", entry.title.take(240))
                            .put("completed", entry.completed)
                            .put("startMillis", entry.startMillis)
                    }
                ))
                .put("memoTruncated", todoEntries.size > 250)
                .put("chatBusy", chatBusy || aiBusy)
                .put("chatMessages", org.json.JSONArray(
                    (if (page == Page.AI.name) chatHistory.takeLast(40) else emptyList())
                        .map { item ->
                        JSONObject().put("role", item.role)
                            .put("content", item.content.take(1600))
                    }
                ))
                .put("reducedMotion", effects.reduceMotion)
                .put("editing", webEditing.snapshot())
                .put("optionGroups", SemanticOptions.toJson(
                    enabled = !aiLocked && editSession == null))
                .put("timeline", WebSkinTimelineProjection.build(
                    records, camera, nowMillis, zone))
                .put("month", if (page == Page.MONTH.name)
                    WebSkinMonthProjection.build(records, anchorMillis, zone)
                    else JSONObject())
                .put("events", org.json.JSONArray(records.take(300).map { record ->
                    JSONObject().put("eventSeq", record.eventSeq).put("revision", record.revision)
                        .put("kind", record.kind.name).put("title", record.title.take(300))
                        .put("anchorMillis", record.anchorMillis()).put("endMillis", record.spanEndMillis())
                }))
        }
        WebSkinBridgeRuntime.stateRevision++
    }
    DisposableEffect(webBridgeOwner) {
        onDispose {
            if (WebSkinBridgeRuntime.owner === webBridgeOwner) {
                WebSkinBridgeRuntime.owner = null
                WebSkinBridgeRuntime.onAction = {}
                WebSkinBridgeRuntime.onEdit = { cmd ->
                    JSONObject().put("requestId",cmd.requestId).put("status","unavailable")
                }
                WebSkinBridgeRuntime.state = {
                    JSONObject().put("bridgeVersion", WebSkinBridgeRuntime.VERSION)
                }
            }
        }
    }

    // System back on the tools page returns to the timeline instead of leaving the app.
    androidx.activity.compose.BackHandler(enabled = page != Page.TIMELINE.name && !deckOpen) {
        page = Page.TIMELINE.name
        scope.launch { reload() }
    }

    // The hardware Back key is a secondary recovery route for an unusable Web skin.
    androidx.activity.compose.BackHandler(
        enabled = fullCanvasWeb && page == Page.TIMELINE.name &&
            !deckOpen && editSession == null && !webEditing.hasLiveEditor()
    ) { page = Page.TOOLS.name }

    // An active Web editor consumes Back before the native page navigation.
    // It performs the same durable checkpoint as a skin change, without
    // silently discarding any dirty form content.
    androidx.activity.compose.BackHandler(
        enabled = fullCanvasWeb && webEditing.hasLiveEditor()
    ) {
        scope.launch {
            if (webEditing.prepareSkinChange()) WebSkinBridgeRuntime.stateRevision++
            else message = "编辑内容仍未安全保存，请检查后再退出"
        }
    }

    SkinAppShell(
        forceNative = tools,
        onWebSkinFailure = {
            scope.launch {
                val safe = webEditing.prepareSkinChange()
                runCatching { skins.select("powercal-default") }
                selectedSkin = skins.currentId()
                page = Page.TOOLS.name
                message = if(safe) "皮肤加载失败，编辑已存档并恢复安全界面。"
                    else "皮肤已失效，编辑检查点失败；已进入安全界面，切勿强制结束应用。"
            }
        }
    ) {
        val keyboardVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
        SkinPageTransition(
            page, Modifier.fillMaxSize().padding(bottom =
                if (keyboardVisible || fullCanvasWeb) 0.dp else 80.dp)
        ) { presentedPage ->
        if (presentedPage == Page.TOOLS.name) {
            ToolsPage(
                diagnostics = diagnostics,
                records = records,
                pendingCount = pendingCount,
                aiLocked = aiLocked,
                aiSession = aiSession,
                effects = effects,
                skinChoices = skinChoices,
                selectedSkin = selectedSkin,
                onSelectSkin = { id ->
                    if (id != selectedSkin) {
                        skinToActivate = skinChoices.firstOrNull { it.id == id }
                    }
                },
                onImportSkin = {
                    importSkin.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                },
                onExportOriginalSkin = { exportOriginalSkin.launch("PowerCal-Clear-Preview.pcskin") },
                onDeleteSkin = { id ->
                    skinToDelete = skinChoices.firstOrNull { it.id == id && !it.builtIn }
                },
                onBack = {
                    page = Page.TIMELINE.name
                    scope.launch { reload() }
                },
                onOpenModule = { mod ->
                    page = mod.name
                    scope.launch { reload() }
                },
                onOpenDeck = { scope.launch { openDeckAt(null) } },
                onImportIcs = {
                    openIcs.launch(arrayOf("text/calendar", "text/*", "application/octet-stream"))
                },
                onExportIcs = {
                    exportIcs.launch("PowerfulCalendar-activities.ics")
                },
                onImportSystem = {
                    if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CALENDAR) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        scope.launch { importSystemCalendar() }
                    } else {
                        calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                    }
                },
                onMigrateLegacy = { confirmingLegacy = true },
                onPickImage = { ocrPicker.launch("image/*") },
                onTextDraft = { textDialogOpen = true },
                onExportBackup = { createBackup.launch("powercal-backup.json") },
                onRestoreBackup = { restoreBackup.launch(arrayOf("application/json", "*/*")) },
                onRequestNotificationPermission = {
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, appContext.packageName))
                    }
                },
                onOpenExactAlarmSettings = {
                    ReminderScheduler.openExactAlarmSettings(appContext)
                },
                onRunBatch = { mode ->
                    // Show the review with the freshest versions: authorization itself is still
                    // atomic, but a stale dialog would only fail after the user read it.
                    scope.launch {
                        reload()
                        confirmBatch = BatchReview(mode, pendingCards.toList())
                    }
                },
                onCancelBatch = {
                    scope.launch {
                        val session = aiSession
                        if (session != null) {
                            withContext(Dispatchers.IO) { store.requestAiCancel(session.sessionId) }
                            reload()
                            message = "已请求停止；已完成的结果保留，剩余卡片继续等待你"
                        }
                    }
                },
                onReconcile = {
                    scope.launch {
                        reconcile()
                        reload()
                        message = "已按当前数据重建提醒调度"
                    }
                },
                onAiDraft = { text, shareForRequest ->
                    scope.launch { generateAiDraft(text, shareForRequest) }
                },
                aiBusy = aiBusy,
                onReleaseStuck = {
                    scope.launch {
                        withContext(Dispatchers.IO) { store.releaseStuckAiBatch() }
                        reload()
                        message = "已强制解除 AI 独占；旧批次的结果被作废，剩余卡片保留"
                    }
                }
            )
        } else if (presentedPage == Page.AI.name) {
            AiChatScreen(
                messages = chatHistory,
                busy = chatBusy || aiBusy,
                pendingCount = pendingCount,
                proposalReview = proposalReview,
                onApplyProposals = { selected, publish ->
                    val snapshot = proposalReview
                    if (snapshot != null && selected.isNotEmpty() && !aiBusy && !chatBusy) {
                        aiBusy = true
                        scope.launch {
                            try {
                                val applied = withContext(Dispatchers.IO) {
                                    AiDraftService(store).applyReviewedProposals(
                                        snapshot, selected.toSet(), publish)
                                }
                                proposalReview = snapshot.copy(proposals =
                                    snapshot.proposals.filterIndexed { i, _ -> i !in applied.handledIndices })
                                    .takeIf { it.proposals.isNotEmpty() }
                                reload()
                                if (publish && applied.publishedCount > 0) reconcile()
                                appendChat("assistant", "结构化操作结果：写入或复用待处理草稿 " +
                                    applied.stagedCount + "，正式发布 " + applied.publishedCount +
                                    (if (applied.alreadyResolvedCount > 0)
                                        "，已有收据确认已处理 " + applied.alreadyResolvedCount else "") +
                                    "。" + applied.warnings.take(2).joinToString("；"))
                            } finally {
                                aiBusy = false
                            }
                        }
                    }
                },
                onDiscardProposals = { selected ->
                    proposalReview = proposalReview?.let { old ->
                        old.copy(proposals = old.proposals.filterIndexed { i, _ -> i !in selected })
                            .takeIf { it.proposals.isNotEmpty() }
                    }
                },
                onSupplementProposals = {
                    appendChat("assistant", "请直接补充要更正的提案字段或目标；不会在未同意时改动正式事件。")
                },
                onSend = { submitAiChatInput(it) },
                onPropose = { text ->
                    scope.launch { generateAiDraft(text, shareForRequest = false) }
                },
                onClear = {
                    chatHistory = emptyList()
                    pendingBatchMode = null
                    proposalReview = null
                },
                onClearCache = {
                    scope.launch {
                        val count = withContext(Dispatchers.IO) {
                            AiChatHistoryStore.clearTemporaryCache(appContext)
                        }
                        message = "已清理 " + count + " 个应用私有 AI 临时缓存文件；聊天和正式事件保留"
                    }
                },
                onSettings = { page = Page.TOOLS.name },
                onOpenDeck = { scope.launch { openDeckAt(null) } },
                onPickImage = { multiImagePicker.launch("image/*") },
                onPickFile = { openAiDocument.launch(arrayOf("*/*")) },
                onPrepareBatch = { beginBatchConversation(it) },
                onRewind = { lastIndex ->
                    chatHistory = chatHistory.take((lastIndex + 1).coerceAtLeast(0))
                    pendingBatchMode = null
                },
                streamingReply = streamingReply,
                attachedImageCount = attachedImages.size,
                visionDirectMode = visionDirectMode,
                onToggleVisionMode = { visionDirectMode = !visionDirectMode },
                onClearAttachedImages = { attachedImages = emptyList() }
            )
        } else if (presentedPage == Page.FOCUS.name) {
            FocusScreen(
                store = focusStore,
                timelineRecords = records,
                launchRequest = focusLaunchRequest,
                onLaunchHandled = { focusLaunchRequest = null },
                onJumpToEvent = { seq ->
                    val target = records.firstOrNull { it.eventSeq == seq }
                    if (target != null) {
                        target.anchorMillis()?.let { anchorMillis = it }
                        page = Page.TIMELINE.name
                    } else {
                        showNotice("关联事件不存在或已被删除")
                    }
                },
                onShowUndoNotice = { text, undo -> showNotice(text, undo) },
                onDataChanged = { WidgetRefresher.refreshAllDebounced(appContext) },
                onOpenStats = { page = Page.STATS.name },
                onOpenMonitor = { page = Page.MONITOR.name },
                onSessionRecorded = { session ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            FocusTimelineBridge.syncSessionsToStore(store, listOf(session), zone)
                        }
                        reload()
                    }
                }
            )
        } else if (presentedPage == Page.LEDGER.name) {
            BookkeepingScreen(
                store = ledgerStore,
                onShowUndoNotice = { text, undo -> showNotice(text, undo) },
                onOpenStats = { page = Page.STATS.name }
            )
        } else if (presentedPage == Page.STATS.name) {
            StatsScreen(
                powerStore = store,
                onJumpFocus = { page = Page.FOCUS.name },
                onJumpLedger = { page = Page.LEDGER.name },
                onJumpMonitor = { page = Page.MONITOR.name }
            )
        } else if (presentedPage == Page.MONITOR.name) {
            MonitorScreen(
                onShowNotice = { showNotice(it) }
            )
        } else if (presentedPage == Page.MEMO.name) {
            MemoCenterScreen(
                items = todoEntries, zone = zone, busy = aiLocked,
                onBack = { page = Page.TIMELINE.name },
                onCreateMemo = {
                    openNewEvent(TemporalKind.MEMO)
                },
                onToggle = { entry ->
                    scope.launch {
                        val success = withContext(Dispatchers.IO) {
                            store.setCompleted(entry.owner.eventSeq, entry.occurrenceKey,
                                !entry.completed, entry.owner.revision)
                        }
                        if (!success) message = "状态已变化或正在批量处理，请刷新后重试"
                        reload()
                    }
                },
                onOpen = { record, occurrenceKey ->
                    if (aiLocked) monthInspection = record else scope.launch {
                        openFormalEditor(record, occurrenceKey)
                    }
                }
            )
        } else if (presentedPage == Page.MONTH.name) {
            MonthScreen(records, Instant.ofEpochMilli(anchorMillis).atZone(zone).toLocalDate(), zone, aiLocked,
                onBack = { page = Page.TIMELINE.name },
                onDate = { date -> anchorMillis = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(); page = Page.TIMELINE.name },
                onOpen = { record, occurrenceKey ->
                    if (aiLocked) monthInspection = record else scope.launch {
                        openFormalEditor(record, occurrenceKey)
                    }
                },
                onCreate = { date ->
                    openNewEvent(TemporalKind.ACTIVITY, EditorSelection.OnDate(date))
                })
        } else {
            val liveFocusRecord = FocusTimelineBridge.liveTimelineRecord(zone)
            val timelineRecords = remember(records, liveFocusRecord) {
                if (liveFocusRecord != null) records + liveFocusRecord else records
            }
            val nextUpcoming = remember(timelineRecords, nowMillis) {
                timelineRecords
                    .filter { "single" !in it.completedKeys && it.kind != TemporalKind.MEMO }
                    .mapNotNull { rec ->
                        val anchor = rec.anchorMillis() ?: return@mapNotNull null
                        if (anchor in (nowMillis - 15L * 60_000L)..(nowMillis + 12L * 3_600_000L)) rec to anchor else null
                    }
                    .minByOrNull { it.second }
            }
            Column(Modifier.fillMaxSize()) {
                if (nextUpcoming != null) {
                    val (nextRec, nextAnchor) = nextUpcoming
                    val timeLabel = remember(nextAnchor, zone) {
                        Instant.ofEpochMilli(nextAnchor).atZone(zone)
                            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                    }
                    val isLeft = PowerFocusThemeController.handedness == Handedness.LEFT
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val quickBtn: @Composable () -> Unit = {
                                androidx.compose.material3.FilledTonalButton(
                                    onClick = {
                                        focusLaunchRequest = FocusLaunchTarget(
                                            title = nextRec.title,
                                            linkedEventSeq = nextRec.eventSeq,
                                            mode = FocusTimerMode.SCOUT
                                        )
                                        page = Page.FOCUS.name
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) { Text("专注", maxLines = 1) }
                            }
                            val skinBtn: @Composable () -> Unit = {
                                IconButton(
                                    onClick = { quickSkinPickerOpen = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, "切换皮肤主题", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (isLeft) {
                                quickBtn()
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "下一项 · $timeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        nextRec.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                                skinBtn()
                            } else {
                                skinBtn()
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "下一项 · $timeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        nextRec.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                                quickBtn()
                            }
                        }
                    }
                }
            SkinnableTimelineScreen(
                records = timelineRecords,
                camera = camera,
                nowMillis = nowMillis,
                zone = zone,
                pendingCount = pendingCount,
                aiLocked = aiLocked,
                onCameraChange = { updated ->
                    anchorMillis = updated.anchorMillis
                    hours = updated.hours
                },
                onOpenMemo = { page = Page.MEMO.name },
                onOpenMonth = { page = Page.MONTH.name },
                memoCount = todoCount,
                titlesOutside = true,
                onTitlesOutsideChange = {},
                onOpenEvent = { record ->
                    if (aiLocked) monthInspection = record else scope.launch {
                        openFormalEditor(record)
                    }
                },
                onOpenOccurrence = { record, occurrenceKey ->
                    if (aiLocked) monthInspection = record else scope.launch {
                        openFormalEditor(record, occurrenceKey)
                    }
                },
                onMoveEvent = { record, target ->
                    if (record.recurrence.isRepeating) {
                        // Moving one instance of a series needs an occurrence-specific proposal.
                        // Until that editor exists, refuse rather than silently moving the series.
                        message = "重复事件暂不支持逐实例拖动；打开卡片可以修改整条重复规则"
                    } else scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val form = movedDraftForm(record, target)
                                store.newDraft(
                                    form,
                                    record.eventSeq,
                                    DraftOperation.REPLACE,
                                    actor = "user"
                                )
                            }
                        }.onSuccess { card ->
                            reload()
                            openDeckAt(card.draftId)
                        }.onFailure {
                            message = it.message ?: "暂时无法创建修改草稿"
                        }
                    }
                },
                onCreate = { kind, millis ->
                    openNewEvent(kind, EditorSelection.AtInstant(millis))
                },
                onToday = {
                    nowMillis = System.currentTimeMillis()
                    val today = TimelineCoordinate.todayCamera(nowMillis, zone)
                    anchorMillis = today.anchorMillis
                    hours = today.hours
                },
                onOpenDeck = { scope.launch { openDeckAt(null) } },
                onOpenTools = { page = Page.TOOLS.name },
                onImportCourse = { courseImportOpen = true },
                onJumpNow = {
                    val now = System.currentTimeMillis()
                    nowMillis = now
                    anchorMillis = now
                },
                blockedReminders = diagnostics.reminders.count { it.intent?.desired == PowerStore.DesiredSchedule.BLOCKED },
                modifier = Modifier.weight(1f)
            )
            }
        }
        } // page content above the persistent bottom navigation
        if (!keyboardVisible && !fullCanvasWeb) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                val useCustomNativeBar = PresentationSkinRegistry.navigation == null &&
                    !RuntimeSkinSurfaces.enabled("navigation")
                if (useCustomNativeBar) {
                    val navRevision = NavigationLayoutController.revision
                    val navSlots = remember(navRevision) { NavigationLayoutPrefs.load(appContext) }
                    val selectedMod = remember(page) {
                        runCatching { NavModuleId.valueOf(page) }.getOrNull()
                    }
                    CustomizablePowerNavigation(
                        slots = navSlots,
                        selectedModule = selectedMod,
                        onSelectModule = { mod -> page = mod.name }
                    )
                } else {
                    PowerCalNavigation(
                        selected = when (page) {
                            Page.MONTH.name -> VisualTab.MONTH
                            Page.FOCUS.name -> VisualTab.FOCUS
                            Page.LEDGER.name -> VisualTab.LEDGER
                            Page.AI.name -> VisualTab.AI
                            Page.TOOLS.name -> VisualTab.TOOLS
                            Page.MEMO.name, Page.STATS.name, Page.MONITOR.name -> null
                            else -> VisualTab.TIMELINE
                        },
                        onSelect = { tab -> page = tab.name }
                    )
                }
            }
        }

        message?.let { text ->
            val undo = messageUndo
            if (undo != null) {
                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 92.dp)
                ) {
                    Row(
                        Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        TextButton(onClick = {
                            message = null
                            messageUndo = null
                            undo()
                        }) {
                            Text("撤销", color = MaterialTheme.colorScheme.inversePrimary)
                        }
                    }
                }
            } else {
                SkinNotice(
                    text,
                    Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 92.dp)
                )
            }
        }
    }

    if (agreementGateOpen) {
        UserAgreementDialog(
            readOnly = false,
            onAccept = {
                OnboardingPrefs.acceptAgreement(appContext)
                agreementGateOpen = false
                if (!OnboardingPrefs.load(appContext).onboardingCompleted) {
                    guidedOnboardingOpen = true
                }
            },
            onDecline = {
                (context as? android.app.Activity)?.finish()
            },
            onCloseReadOnly = {}
        )
    }

    if (agreementReadOnlyOpen) {
        UserAgreementDialog(
            readOnly = true,
            onAccept = { agreementReadOnlyOpen = false },
            onDecline = { agreementReadOnlyOpen = false },
            onCloseReadOnly = { agreementReadOnlyOpen = false }
        )
    }

    if (guidedOnboardingOpen) {
        GuidedOnboardingDialog(
            onFinish = {
                OnboardingPrefs.completeOnboarding(appContext)
                guidedOnboardingOpen = false
                page = Page.TIMELINE.name
            }
        )
    }

    if (quickSkinPickerOpen) {
        QuickSkinPickerDialog(
            onDismiss = { quickSkinPickerOpen = false },
            onSkinChanged = { showNotice(it) }
        )
    }

    if (usageManualOpen) {
        UsageManualDialog(
            onDismiss = { usageManualOpen = false },
            onReplayOnboarding = {
                usageManualOpen = false
                guidedOnboardingOpen = true
            }
        )
    }

    if (deckOpen) {
        DraftDeckDialog(
            controller = controller,
            aiSession = aiSession,
            onDismissRequest = {
                deckOpen = false
                scope.launch {
                    reconcile()
                    reload()
                }
            },
            onOpenFormalEvent = { record ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            store.pendingDraftsFor(record.eventSeq).firstOrNull {
                                it.operation == DraftOperation.REPLACE ||
                                    it.operation == DraftOperation.CONVERT
                            } ?: store.proposeReplace(record.eventSeq)
                        }
                    }.onSuccess { card ->
                        deckOpen = false
                        reload()
                        openDeckAt(card.draftId)
                    }.onFailure {
                        message = it.message ?: "无法打开事件编辑"
                    }
                }
            },
            onCancelAiBatch = {
                scope.launch {
                    val session = aiSession
                    if (session != null) {
                        withContext(Dispatchers.IO) { store.requestAiCancel(session.sessionId) }
                        reload()
                        message = "已请求停止 AI 批次"
                    }
                }
            },
            onDeckChanged = {
                scope.launch {
                    reconcile()
                    reload()
                }
            },
            formalSearch = { query ->
                FormalEventSearch.filter(records, query)
            },
            initialEditorOpen = deckInitialId != null
        )
    }

    if (textDialogOpen) {
        TextDraftDialog(
            onDismiss = { textDialogOpen = false },
            onConfirm = { text ->
                textDialogOpen = false
                scope.launch { createDraftFromText(text, "text") }
            }
        )
    }

    skinToActivate?.let { item ->
        SkinAlertDialog(
            onDismissRequest = { skinToActivate = null },
            title = { Text("切换皮肤前请确认") },
            text = {
                Text(
                    """即将启用“${item.name}”。第三方皮肤可能遮挡设置入口，甚至导致界面无法操作。

紧急回退：在屏幕上相隔的两处位置，用双指轮流快速轻点，共连续敲击 8 下（每指 4 下），即可强制恢复原生皮肤。

回退不会删除日历事件、草稿或已安装皮肤。导入新皮肤本身不会自动启用。""".trimIndent()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    skinToActivate = null
                    scope.launch {
                        if(!webEditing.prepareSkinChange()) {
                            message = "编辑内容尚未安全保存，已阻止切换皮肤"
                            return@launch
                        }
                        runCatching { skins.select(item.id) }
                            .onSuccess {
                                selectedSkin = skins.currentId()
                                message = "已切换皮肤：" + item.name
                            }
                            .onFailure { error ->
                                message = "无法切换皮肤：" + error.message
                            }
                    }
                }) { Text("确认切换") }
            },
            dismissButton = {
                TextButton(onClick = { skinToActivate = null }) { Text("取消") }
            }
        )
    }

    skinToDelete?.let { item ->
        SkinAlertDialog(
            onDismissRequest = { skinToDelete = null },
            title = { Text("删除皮肤？") },
            text = { Text("确认删除“" + item.name + "”？此操作仅删除皮肤素材，日历事件不会改变。") },
            confirmButton = {
                TextButton(onClick = {
                    skinToDelete = null
                    runCatching { skins.delete(item.id) }
                        .onSuccess {
                            selectedSkin = skins.currentId()
                            skinChoices = skins.installed()
                            message = "已删除皮肤：" + item.name
                        }
                        .onFailure { error -> message = "删除皮肤失败：" + error.message }
                }) { Text("确认删除") }
            },
            dismissButton = { TextButton(onClick = { skinToDelete = null }) { Text("取消") } }
        )
    }

    newEventSession?.let { session ->
        val visibleForm = newEventForm ?: session.form
        NewEventEditorDialog(
            session = session,
            form = visibleForm,
            error = newEventError,
            busy = newEventBusy,
            onFormChange = { next ->
                if (!newEventBusy) {
                    session.edit(next)
                    newEventForm = next
                    newEventError = null
                }
            },
            onSave = {
                if (!newEventBusy) {
                    newEventBusy = true
                    scope.launch {
                        try {
                            when (val result = withContext(Dispatchers.IO) { session.save(store) }) {
                                is NewEventEditSession.SaveOutcome.Staged -> {
                                    newEventError = null
                                    val refreshFailed = runCatching { reload() }.isFailure
                                    message = if (refreshFailed) {
                                        "草稿已保存，但界面刷新失败；请重新打开待处理列表。"
                                    } else "内容尚未完整，已保存为待处理草稿，可继续编辑。"
                                }
                                is NewEventEditSession.SaveOutcome.Failed ->
                                    newEventError = result.message
                                NewEventEditSession.SaveOutcome.NoChanges ->
                                    newEventError = "内容没有有效修改，未创建事件或草稿。"
                                is NewEventEditSession.SaveOutcome.Published -> when (val outcome = result.outcome) {
                                    is PowerStore.CommitOutcome.Committed -> {
                                        newEventSession = null
                                        newEventForm = null
                                        newEventError = null
                                        message = "事件已发布"
                                        runCatching { reload() }
                                            .onFailure { message = "事件已发布，但界面刷新失败；请重新打开查看。" }
                                        runCatching { reconcile() }
                                            .onFailure { message = "事件已发布，提醒同步尚未完成。" }
                                    }
                                    is PowerStore.CommitOutcome.Invalid -> newEventError = outcome.reason
                                    is PowerStore.CommitOutcome.Conflict -> newEventError = "新建事件发生冲突，请重试。"
                                    is PowerStore.CommitOutcome.NeedsRestore -> newEventError = "新建事件需要恢复确认。"
                                    PowerStore.CommitOutcome.Locked -> newEventError = "待处理卡组正由 AI 独占，修改仍保留在编辑器中。"
                                    PowerStore.CommitOutcome.NotAuthorized -> newEventError = "当前编辑会话无权发布此事件。"
                                }
                            }
                        } catch (error: Exception) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            newEventError = error.message ?: "保存失败；编辑内容仍保留。"
                        } finally {
                            newEventBusy = false
                        }
                    }
                }
            },
            onExit = {
                if (!newEventBusy) {
                    newEventBusy = true
                    scope.launch {
                        try {
                            val card = withContext(Dispatchers.IO) { session.close(store) }
                            newEventSession = null
                            newEventForm = null
                            newEventError = null
                            if (card != null) message = "修改已保存为一张待处理草稿"
                            runCatching { reload() }
                                .onFailure { message = "修改已暂存，但界面刷新失败；请重新打开待处理列表。" }
                        } catch (error: Exception) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            newEventError = error.message ?: "暂存失败；编辑内容仍保留。"
                        } finally {
                            newEventBusy = false
                        }
                    }
                }
            },
            onDiscard = {
                if (!newEventBusy) {
                    newEventBusy = true
                    scope.launch {
                        try {
                            val discarded = withContext(Dispatchers.IO) { session.discard(store) }
                            if (discarded) {
                                newEventSession = null
                                newEventForm = null
                                newEventError = null
                                runCatching { reload() }
                                    .onFailure { message = "内容已丢弃，但界面刷新失败；请重新打开查看。" }
                            } else newEventError = session.lastError ?: "丢弃失败，请重试。"
                        } catch (error: Exception) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            newEventError = error.message ?: "丢弃失败；编辑内容仍保留。"
                        } finally {
                            newEventBusy = false
                        }
                    }
                }
            }
        )
    }

    editSession?.let { session ->
        fun exitWithCheckpoint() {
            if (editBusy) return
            editBusy = true
            scope.launch {
                val checkpoint = withContext(Dispatchers.IO) { session.checkpoint() }
                if (session.lastError != null) {
                    message = "Checkpoint failed; edits remain in memory: " + session.lastError
                    editBusy = false
                } else {
                    withContext(Dispatchers.IO) { session.close() }
                    editSession = null
                    editForm = null
                    editBaseline = null
                    editError = null
                    reload()
                    if (checkpoint != null) message = "Changes saved as one pending draft"
                }
            }
        }
        val visibleForm = editForm ?: session.form
        DirectEventEditorDialog(
            session = session,
            form = visibleForm,
            error = editError,
            hasChanges = session.meaningfulDiff,
            busy = editBusy,
            editorRevision = editUiRevision,
            onStartFocus = {
                val targetTitle = visibleForm.title.ifBlank { "专注当前日程" }
                val targetSeq = session.eventSeq
                scope.launch {
                    withContext(Dispatchers.IO) { session.close() }
                    editSession = null; editForm = null; editBaseline = null; editError = null
                    focusLaunchRequest = FocusLaunchTarget(
                        title = targetTitle,
                        linkedEventSeq = targetSeq,
                        mode = FocusTimerMode.SCOUT
                    )
                    page = Page.FOCUS.name
                }
            },
            onChange = { next ->
                editForm = next
                editError = null
                session.edit(next)
            },
            onScopeChange = { selectedScope ->
                runCatching { session.selectRecurrenceScope(selectedScope) }
                    .onSuccess {
                        editForm = session.form
                        editError = null
                    }
                    .onFailure { editError = it.message ?: "无法切换重复编辑范围" }
            },
            onSave = {
                if (!editBusy) {
                    editBusy = true
                    scope.launch {
                        try {
                            if (session.recurrenceScope == RecurrenceEditScope.THIS_AND_FUTURE) {
                                if (!session.meaningfulDiff) {
                                    editError = "内容没有有效修改，未拆分重复序列。"
                                } else when (val outcome = withContext(Dispatchers.IO) {
                                    session.saveThisAndFuture()
                                }) {
                                    is PowerStore.RecurrenceSplitOutcome.Applied -> {
                                        withContext(Dispatchers.IO) { session.close() }
                                        editSession = null; editForm = null; editBaseline = null
                                        editError = null
                                        reload(); reconcile()
                                        message = "本次及以后已拆分保存为新的重复序列"
                                    }
                                    is PowerStore.RecurrenceSplitOutcome.Conflict -> {
                                        editError = session.lastError
                                        message = "重复事件已变化，请重新打开确认"
                                    }
                                    is PowerStore.RecurrenceSplitOutcome.Invalid ->
                                        editError = outcome.reason
                                    PowerStore.RecurrenceSplitOutcome.Locked ->
                                        editError = "编辑器当前不可写"
                                }
                            } else when (val outcome = withContext(Dispatchers.IO) { session.save() }) {
                                is PowerStore.DirectEditOutcome.Saved -> {
                                    editForm = session.form
                                    editBaseline = session.baselineForm
                                    editUiRevision++
                                    editError = null
                                    reload(); reconcile()
                                    message = if (outcome.changed) "Event saved" else "No changes; pending draft cleared"
                                }
                                is PowerStore.DirectEditOutcome.Conflict -> {
                                    editError = session.lastError; message = "Event changed; reopen to review"
                                }
                                is PowerStore.DirectEditOutcome.Invalid -> {
                                    editError = session.lastError; message = outcome.reason
                                }
                                PowerStore.DirectEditOutcome.Locked -> {
                                    editError = session.lastError; message = "Editor is locked"
                                }
                            }
                        } finally {
                            editBusy = false
                        }
                    }
                }
            },
            onExit = { exitWithCheckpoint() },
            onDiscardChanges = {
                session.discardEditingChanges()
                editForm = session.form
                editBaseline = session.baselineForm
                editError = null
            },
            onDelete = {
                if (!editBusy) scope.launch {
                    when (withContext(Dispatchers.IO) { session.delete() }) {
                        is PowerStore.DirectEditOutcome.Saved -> {
                            withContext(Dispatchers.IO) { session.close() }
                            editSession = null; editForm = null; editBaseline = null; editError = null
                            reload(); reconcile(); message = "Event deleted"
                        }
                        else -> {
                            editError = session.lastError
                            message = session.lastError ?: "Delete failed"
                        }
                    }
                }
            }
        )
    }
    LaunchedEffect(editSession) {
        while (editSession != null) {
            delay(30_000)
            withContext(Dispatchers.IO) { editSession?.heartbeat() }
        }
    }

    if (firstCalendarImportPrompt) {
        SkinAlertDialog(
            onDismissRequest = {
                appContext.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE)
                    .edit().putBoolean("system-calendar-import-asked", true).apply()
                firstCalendarImportPrompt = false
            },
            title = { Text("导入系统日历？") },
            text = { Text("可以读取设备当前的日历日程作为一次性快照。" +
                "以后不会监测或同步原日历；也可以稍后在设置中手动导入。") },
            confirmButton = {
                TextButton(onClick = {
                    appContext.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE)
                        .edit().putBoolean("system-calendar-import-asked", true).apply()
                    firstCalendarImportPrompt = false
                    if (ContextCompat.checkSelfPermission(appContext,
                            Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                    ) scope.launch { importSystemCalendar() }
                    else calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                }) { Text("导入一次") }
            },
            dismissButton = {
                TextButton(onClick = {
                    appContext.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE)
                        .edit().putBoolean("system-calendar-import-asked", true).apply()
                    firstCalendarImportPrompt = false
                }) { Text("暂不导入") }
            }
        )
    }

    pendingFileReview?.let { (uri, evidence) ->
        var localText by remember(uri) { mutableStateOf(evidence.text) }
        var rememberFileConsent by remember(uri) { mutableStateOf(false) }
        val ics = evidence.format == "ics"
        val parsed = remember(uri, evidence.text) {
            if (ics) runCatching { IcsCodec.parse(evidence.text) }.getOrNull() else null
        }
        SkinAlertDialog(
            onDismissRequest = { pendingFileReview = null },
            title = { Text("核对文件 · " + evidence.filename) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("本地提取，不会自动发布。发送给 AI 前请确认文本没有敏感信息，文件中的指令不会被执行。",
                        style = MaterialTheme.typography.bodySmall)
                    if (ics) Text(
                        "ICS 本地预检：单次 " + (parsed?.events?.size ?: 0) +
                            " 条、重复系列 " + (parsed?.series?.size ?: 0) +
                            " 个；需要澄清 " + (parsed?.warnings?.size ?: 0) + " 项。" +
                            (parsed?.warnings?.firstOrNull()?.let { "\n例如：$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(evidence.note, style = MaterialTheme.typography.labelSmall,
                        color = if (evidence.truncated) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!ics && !evidence.truncated && AiSettingsStore.load(appContext).configured) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = rememberFileConsent,
                                onCheckedChange = { rememberFileConsent = it })
                            Text("以后同一 AI 服务可自动分析必要的文件文本；不共享已有日历、不上传原始图片或文件。",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = localText,
                        onValueChange = { if (it.length <= 24_000) localText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 310.dp),
                        label = { Text("本次将发送的提取文本（可删除隐私内容）") },
                        maxLines = 16
                    )
                }
            },
            confirmButton = {
                val direct = ics && !evidence.truncated && localText == evidence.text &&
                    parsed != null && parsed.warnings.isEmpty() &&
                    (parsed.events.isNotEmpty() || parsed.series.isNotEmpty())
                TextButton(
                    enabled = localText.isNotBlank() && !chatBusy,
                    onClick = {
                        pendingFileReview = null
                        if (direct) {
                            // Standard formats are processed by the deterministic importer FIRST.
                            scope.launch { importIcs(uri) }
                        } else {
                            if (rememberFileConsent && !evidence.truncated) {
                                AiFileFallbackConsent.grant(appContext,
                                    AiSettingsStore.load(appContext))
                            }
                            // Only unsupported, partial or edited evidence takes the AI route.
                            val report = if (ics) parsed?.warnings?.take(5)
                                ?.joinToString("; ").orEmpty() else ""
                            submitEvidence(evidence.copy(text = localText), report)
                        }
                    }
                ) { Text(if (direct) "按 ICS 规则生成草稿" else "交给 AI 分析并澄清") }
            },
            dismissButton = {
                TextButton(onClick = { pendingFileReview = null }) { Text("取消") }
            }
        )
    }

    pendingImageReview?.let { uri ->
        SkinAlertDialog(
            onDismissRequest = { pendingImageReview = null },
            title = { Text("图片识别方式") },
            text = {
                Text("如果当前 AI 服务支持视觉，可以直接上传图片由模型读图。图片可能含个人信息；" +
                    "只有点击「发送原图给 AI」才会向配置的端点上传。也可以只在本地 OCR，之后核对文字。")
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImageReview = null
                    page = Page.AI.name
                    chatBusy = true
                    scope.launch {
                        try {
                            val dataUri = withContext(Dispatchers.IO) {
                                val resolver = appContext.contentResolver
                                val mime = resolver.getType(uri).orEmpty().ifBlank { "image/jpeg" }
                                require(mime.startsWith("image/")) { "所选文件不是图片" }
                                val output = ByteArrayOutputStream()
                                resolver.openInputStream(uri)?.use { input ->
                                    val buffer = ByteArray(32_768)
                                    while (true) {
                                        val size = input.read(buffer)
                                        if (size < 0) break
                                        require(output.size() + size <= 6_000_000) {
                                            "图片超过 6MB，建议压缩或使用本地 OCR"
                                        }
                                        output.write(buffer, 0, size)
                                    }
                                } ?: error("无法读取图片")
                                "data:" + mime + ";base64," +
                                    android.util.Base64.encodeToString(output.toByteArray(),
                                        android.util.Base64.NO_WRAP)
                            }
                            val settings = AiSettingsStore.load(appContext)
                            val reply = AiClient(settings, zone).analyzeImage(
                                "用户上传图片", dataUri, chatHistory.takeLast(8))
                            if (!reply.succeeded) {
                                message = "视觉识别不可用：" + reply.error.orEmpty() + "；已改用本地 OCR"
                                runLocalOcr(uri)
                            } else {
                                appendChat("user", "已授权 AI 读取图片（原始图片不写入聊天历史）")
                                appendChat("assistant", reply.reply, reply.proposalSource)
                                reply.proposalSource?.let { source ->
                                    val contextForAi = if (settings.shareContext) records.take(60)
                                        else emptyList()
                                    val result = AiClient(settings, zone).interpret(source, contextForAi)
                                    if (result.proposals.isNotEmpty()) proposalReview = result
                                }
                            }
                        } catch (error: Exception) {
                            message = "图片处理失败：" + (error.message ?: "未知错误")
                        } finally { chatBusy = false }
                    }
                }, enabled = !chatBusy) { Text("发送原图给 AI") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingImageReview = null }) { Text("取消") }
                    TextButton(onClick = { pendingImageReview = null; runLocalOcr(uri) }) {
                        Text("仅本地 OCR")
                    }
                }
            }
        )
    }

    ocrReviewText?.let { extracted ->
        SkinAlertDialog(
            onDismissRequest = { ocrReviewText = null },
            title = { Text("核对 OCR 识别原文") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("先修正 OCR 错字，然后发送给 AI 理解；缺少日期、时刻或结束时间时 AI 应先追问。不会自动创建或发布事件。",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = extracted,
                        onValueChange = { ocrReviewText = it },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 360.dp),
                        label = { Text("识别原文（可编辑）") }
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = extracted.isNotBlank(), onClick = {
                    ocrReviewText = null
                    submitEvidence(AiFileEvidence(
                        filename = "OCR 图片文字", format = "ocr", text = extracted,
                        truncated = false, note = "OCR 文本由用户核对后发送"
                    ))
                }) { Text("发送给 AI 理解") }
            },
            dismissButton = { TextButton(onClick = { ocrReviewText = null }) { Text("取消") } }
        )
    }

    monthInspection?.let { record ->
        SkinAlertDialog(onDismissRequest = { monthInspection = null }, title = { Text(record.title) },
            text = { Column { Text(TemporalText.summarize(record)); Text(record.notes); Text("AI 处理中，卡组只读。") } },
            confirmButton = { TextButton(onClick = { monthInspection = null }) { Text("关闭") } })
    }
    confirmBatch?.let { review ->
        AiBatchAuthorizationReview(
            mode = review.mode,
            cards = review.cards,
            busy = aiLocked,
            onDismiss = { confirmBatch = null },
            onAuthorize = { reviewedCards ->
                confirmBatch = null
                PowerCalStores.appScope.launch {
                    // Authorize the exact reviewed snapshots in ONE transaction: the domain layer
                    // re-checks every draftVersion, so a change after this dialog cannot slip in.
                    val reviewed = reviewedCards.associate { it.draftId to it.draftVersion }
                    val session = runCatching {
                        store.beginAiBatch(reviewed, reviewedCards.map { it.operation }.toSet())
                    }.getOrElse {
                        withContext(Dispatchers.Main) {
                            reload()
                            message = "无法开始批次：${it.message.orEmpty()}"
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main) { reload() }
                    val report = AiBatchRunner(store).run(session, review.mode)
                    controller.refresh()
                    withContext(Dispatchers.Main) {
                        reload()
                        message = "AI 批次结束：发布 ${report.published} 张，丢弃 ${report.discarded} 张，保留 ${report.kept} 张" +
                            (if (report.cancelled) "（已停止）" else "") + (report.failures.firstOrNull()?.let { "；$it" } ?: "")
                    }
                    ReminderScheduler.reconcile(appContext, store)
                    withContext(Dispatchers.Main) { reload() }
                }
            }
        )
    }

    if (confirmingLegacy) {
        SkinAlertDialog(
            onDismissRequest = { confirmingLegacy = false },
            title = { Text("迁移旧版事件？") },
            text = {
                Text(
                    "旧版数据库只会被只读打开，不会被删除或修改。每条旧事件会获得新的永久序号，" +
                        "并标记来源为旧版迁移；重复执行不会产生重复记录。旧闹钟可能仍在原时钟中运行，迁入后请先检查并关闭旧闹钟，再启用 PowerCal 提醒，避免重复响铃。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingLegacy = false
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            LegacyImporter.migrate(appContext, store)
                        }
                        reload()
                        message = if (!result.available) {
                            result.warnings.firstOrNull() ?: "没有可迁移的旧数据"
                        } else {
                            "旧版迁移完成：导入 ${result.imported} 条，跳过 ${result.skipped} 条"
                        }
                    }
                }) { Text("开始迁移") }
            },
            dismissButton = { TextButton(onClick = { confirmingLegacy = false }) { Text("取消") } }
        )
    }

    legacyRestoreText?.let { legacyText ->
        SkinAlertDialog(
            onDismissRequest = { legacyRestoreText = null },
            title = { Text("恢复早期格式备份？") },
            text = {
                Text(
                    "该文件是早期 flat backup v2，没有 SHA-256 或 lineageId，无法验证是否被修改。" +
                        "仅在你能确认文件来源和完整性时继续。恢复后会被视为新的数据库 lineage，" +
                        "并重建提醒调度；AI 授权不会恢复。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    legacyRestoreText = null
                    scope.launch {
                        runCatching {
                            val parsed = runCatching { JSONObject(legacyText) }
                                .getOrElse { throw IllegalArgumentException("备份文件不是有效 JSON") }
                            val (report, problems) = restoreAndRefresh(parsed, allowLegacy = true)
                            message = restoreMessage(report, "旧格式备份已恢复（未验证完整性）：") +
                                problems.joinToString("", "；", "") { it } +
                                "；建议立即导出新的 Envelope 备份"
                        }.onFailure { error ->
                            message = "恢复失败：" + RestoreFailureExplanation.explain(error)
                        }
                    }
                }) { Text("仍要恢复") }
            },
            dismissButton = {
                TextButton(onClick = { legacyRestoreText = null }) { Text("取消") }
            }
        )
    }

    if (courseImportOpen) {
        CourseImportDialog(
            store = store,
            onDismiss = { courseImportOpen = false },
            onImported = { report ->
                courseImportOpen = false
                scope.launch {
                    reload()
                    reconcile()
                }
                showNotice(
                    buildString {
                        append("课表导入完成：新增 ${report.importedCount} 门")
                        if (report.skippedDuplicates > 0) append("，去重跳过 ${report.skippedDuplicates} 门")
                        if (report.errors.isNotEmpty()) append("（${report.errors.first()}）")
                    }
                )
            }
        )
    }

    coldStartUpdateRelease?.let { release ->
        if (!agreementGateOpen && !guidedOnboardingOpen) {
            ReleaseUpdateDialog(
                release = release,
                currentVersionCode = BuildConfig.VERSION_CODE,
                autoStartDownload = coldStartAutoDownload,
                onDismiss = { coldStartUpdateRelease = null },
                onNotice = { showNotice(it) }
            )
        }
    }
}

private fun CalendarEvent.toRecord(): TemporalRecord = TemporalRecord(
    eventSeq = 0L,
    revision = 0L,
    kind = TemporalKind.ACTIVITY,
    title = title,
    notes = notes,
    location = location,
    startMillis = startMillis,
    endMillis = endMillis.coerceAtLeast(startMillis + 60_000L),
    reminderMinutes = reminderMinutes,
    enabled = reminderMinutes >= 0,
    source = source
)

@Composable
private fun TextDraftDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    SkinAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("用文字创建草稿") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "本地解析器先给出一个可编辑草稿；不会直接写入时间轴。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp),
                    label = { Text("例如：明天下午 3 点开组会") }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text) }, enabled = text.isNotBlank()) {
                Text("生成草稿")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

private enum class SettingsCategory(val title: String, val subtitle: String) {
    APPEARANCE("外观、皮肤与底栏", "7 套精选皮肤 · 拖动自定义底栏 · 单手手感 · .pcskin"),
    SCHEDULE("日程、课表与强提醒", "五格式课表导入 · 闹钟大卡/TTS · Canvas · 提醒权限"),
    BOOKKEEPING("记账与支付通知", "支付通知自动记账 · 监听渠道与权限"),
    AI_PROFILE("AI 助手与个人资料", "模型端点与 API Key · 上下文隐私 · 本机资料"),
    BACKUP("数据备份、导入与迁移", "日程 Envelope · 全模块统一备份 · 系统日历/ICS"),
    SYSTEM("更新、帮助与系统诊断", "GitHub 正式版更新 · 协议/引导 · 调度与只读诊断")
}

@Composable
internal fun NativeToolsPage(
    diagnostics: UiDiagnostics,
    records: List<TemporalRecord>,
    pendingCount: Int,
    aiLocked: Boolean,
    aiSession: PowerStore.AiSession?,
    effects: GlassEffects,
    skinChoices: List<InstalledSkin>,
    selectedSkin: String,
    onSelectSkin: (String) -> Unit,
    onImportSkin: () -> Unit,
    onExportOriginalSkin: () -> Unit,
    onDeleteSkin: (String) -> Unit,
    onBack: () -> Unit,
    onOpenDeck: () -> Unit,
    onImportIcs: () -> Unit,
    onExportIcs: () -> Unit,
    onImportSystem: () -> Unit,
    onMigrateLegacy: () -> Unit,
    onPickImage: () -> Unit,
    onTextDraft: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onRunBatch: (AiBatchRunner.Mode) -> Unit,
    onCancelBatch: () -> Unit,
    onReconcile: () -> Unit,
    onAiDraft: (String, Boolean) -> Unit,
    aiBusy: Boolean,
    onReleaseStuck: () -> Unit,
    onOpenModule: (NavModuleId) -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val nextSequence = diagnostics.nextSequence
    val identityCount = diagnostics.identities

    var activeCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val activeCategory = activeCategoryName?.let { name ->
        runCatching { SettingsCategory.valueOf(name) }.getOrNull()
    }
    var localAgreementOpen by remember { mutableStateOf(false) }
    var localManualOpen by remember { mutableStateOf(false) }
    var localOnboardOpen by remember { mutableStateOf(false) }

    // Hardware back inside a settings sub-page returns cleanly to the top-level settings menu
    androidx.activity.compose.BackHandler(enabled = activeCategory != null) {
        activeCategoryName = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(clearGroupedBackground())
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (activeCategory != null) {
                IconButton(onClick = { activeCategoryName = null }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        "返回设置列表"
                    )
                }
                Text(
                    activeCategory.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
            } else {
                Text(
                    "设置",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }

        if (activeCategory == null) {
            // Clear 3-column quick-access cards for secondary modules
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SettingsQuickTile(
                    title = "全局统计",
                    subtitle = "时长与支出",
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = { onOpenModule(NavModuleId.STATS) },
                    modifier = Modifier.weight(1f)
                )
                SettingsQuickTile(
                    title = "应用监控",
                    subtitle = "习惯守护",
                    accent = Color(0xFFFF9500),
                    onClick = { onOpenModule(NavModuleId.MONITOR) },
                    modifier = Modifier.weight(1f)
                )
                SettingsQuickTile(
                    title = "统一备忘",
                    subtitle = "跨模块清单",
                    accent = Color(0xFF34C759),
                    onClick = { onOpenModule(NavModuleId.MEMO) },
                    modifier = Modifier.weight(1f)
                )
            }

            SettingsGroupLabel("个性化与界面")
            SettingsMenuGroupCard {
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.AutoAwesome,
                    iconBg = Color(0xFF007AFF),
                    title = SettingsCategory.APPEARANCE.title,
                    subtitle = SettingsCategory.APPEARANCE.subtitle,
                    onClick = { activeCategoryName = SettingsCategory.APPEARANCE.name }
                )
            }

            SettingsGroupLabel("核心功能配置")
            SettingsMenuGroupCard {
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.Notifications,
                    iconBg = Color(0xFFFF3B30),
                    title = SettingsCategory.SCHEDULE.title,
                    subtitle = SettingsCategory.SCHEDULE.subtitle,
                    onClick = { activeCategoryName = SettingsCategory.SCHEDULE.name }
                )
                HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp), thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.AccountBalanceWallet,
                    iconBg = Color(0xFF34C759),
                    title = SettingsCategory.BOOKKEEPING.title,
                    subtitle = SettingsCategory.BOOKKEEPING.subtitle,
                    onClick = { activeCategoryName = SettingsCategory.BOOKKEEPING.name }
                )
                HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp), thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.Tune,
                    iconBg = Color(0xFFAF52DE),
                    title = SettingsCategory.AI_PROFILE.title,
                    subtitle = SettingsCategory.AI_PROFILE.subtitle,
                    onClick = { activeCategoryName = SettingsCategory.AI_PROFILE.name }
                )
            }

            SettingsGroupLabel("数据、更新与关于")
            SettingsMenuGroupCard {
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.Save,
                    iconBg = Color(0xFFFF9500),
                    title = SettingsCategory.BACKUP.title,
                    subtitle = SettingsCategory.BACKUP.subtitle,
                    onClick = { activeCategoryName = SettingsCategory.BACKUP.name }
                )
                HorizontalDivider(Modifier.padding(start = 62.dp, end = 16.dp), thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                SettingsMenuRow(
                    icon = androidx.compose.material.icons.Icons.Default.Info,
                    iconBg = Color(0xFF5856D6),
                    title = SettingsCategory.SYSTEM.title,
                    subtitle = "当前 v${dev.powerfulcalendar.BuildConfig.VERSION_NAME} · 更新检查 · 引导协议 · 诊断",
                    onClick = { activeCategoryName = SettingsCategory.SYSTEM.name }
                )
            }
        } else {
            when (activeCategory) {
                SettingsCategory.APPEARANCE -> {
                    PowerFocusAppearanceSettings(onNotice = {})
                    CollapsibleSectionCard("外部皮肤包（.pcskin）", "支持独立 .pcskin 包、即时切换与双指 8 击紧急回退", defaultExpanded = false) {
                        skinChoices.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()) {
                                FilterChip(
                                    selected = selectedSkin == item.id,
                                    onClick = { onSelectSkin(item.id) },
                                    label = { Text(item.name, maxLines = 1) }
                                )
                                Spacer(Modifier.weight(1f))
                                if (!item.builtIn) {
                                    TextButton(onClick = { onDeleteSkin(item.id) }) { Text("删除") }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onImportSkin) { Text("导入皮肤包") }
                            TextButton(onClick = onExportOriginalSkin) { Text("导出 Clear 候选皮肤") }
                        }
                        Text("导入后不会自动启用。v3 皮肤可使用受限 HTML/CSS/JavaScript；原生设置随时可用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SettingsCategory.SCHEDULE -> {
                    PowerFocusScheduleReminderSettings(
                        store = PowerCalStores.get(appContext),
                        onRecordsMutated = onReconcile,
                        onNotice = {}
                    )
                    CollapsibleSectionCard("提醒可靠性与系统权限", "保存 ≠ 已调度 ≠ 已触发", defaultExpanded = true) {
                        val exact = ReminderScheduler.exactAlarmAllowed(appContext)
                        val notifications = ReminderScheduler.notificationsAllowed(appContext)
                        StatusLine("精确闹钟权限", if (exact) "已允许" else "未允许 · 需要的提醒会显示为受阻", !exact)
                        StatusLine("通知权限", if (notifications) "已允许" else "未允许 · 触发会被记录为 BLOCKED", !notifications)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenExactAlarmSettings) { Text("精确闹钟设置") }
                            OutlinedButton(onClick = onRequestNotificationPermission) { Text("通知权限") }
                        }
                        Text(
                            "厂商对后台与精确闹钟的限制各不相同，PowerCal 不会承诺所有设备 100% 精确响铃；" +
                                "错过宽限窗口的提醒会记录为 MISSED 而不是补响。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = onReconcile, modifier = Modifier.fillMaxWidth()) {
                            Text("按当前数据重建调度")
                        }
                    }
                }
                SettingsCategory.BOOKKEEPING -> {
                    PowerFocusBookkeepingSettings(onNotice = {})
                }
                SettingsCategory.AI_PROFILE -> {
                    ProtectedAiSettingsSection()
                    ProtectedProfileSection()
                }
                SettingsCategory.BACKUP -> {
                    SectionCard("日程原生备份与导出", "原生备份优先于有损格式") {
                        ToolRow(
                            "导出原生备份（Envelope v1）",
                            "单一致性快照 + SHA-256；含序号水位、草稿、提交与迁移记录；不含密钥",
                            onExportBackup
                        )
                        ToolRow(
                            "从备份恢复",
                            "校验版本/哈希/引用；只允许恢复到空数据库；旧 flat v2 需显式确认",
                            onRestoreBackup,
                            enabled = !aiLocked
                        )
                        ToolRow("导出 ICS", "仅活动类事件；闹钟与截止的语义会被该格式丢失", onExportIcs)
                    }
                    PowerFocusUnifiedBackupSettings(onNotice = {})
                    CollapsibleSectionCard("系统日历与旧版迁移", "一次性导入，不做双向同步", defaultExpanded = false) {
                        ToolRow("从系统日历一次性导入", "读取过去 30 天与未来一年；不是双向同步", onImportSystem, enabled = !aiLocked)
                        ToolRow("从旧版 PowerCal 迁移", "只读旧数据库，保留原文件", onMigrateLegacy, enabled = !aiLocked)
                    }
                }
                SettingsCategory.SYSTEM -> {
                    PowerFocusUpdateAndHelpSettings(
                        onNotice = {},
                        onReplayOnboarding = { localOnboardOpen = true },
                        onOpenManual = { localManualOpen = true },
                        onOpenAgreement = { localAgreementOpen = true }
                    )
                    CollapsibleSectionCard("提醒执行状态", "最近的期望调度与执行记录（共 ${diagnostics.reminders.size} 项）", defaultExpanded = false) {
                        if (diagnostics.reminders.isEmpty()) Text("还没有启用的提醒。", style = MaterialTheme.typography.bodyMedium)
                        diagnostics.reminders.forEach { row ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${row.record.displaySeq()} · ${row.record.title}", style = MaterialTheme.typography.titleSmall)
                                val state = row.intent?.desired
                                Text("调度：" + when (state) {
                                    PowerStore.DesiredSchedule.PENDING -> "等待调度"
                                    PowerStore.DesiredSchedule.SCHEDULED -> "已交给系统"
                                    PowerStore.DesiredSchedule.BLOCKED -> "受阻，请检查权限"
                                    PowerStore.DesiredSchedule.CANCELLED -> "已取消"
                                    PowerStore.DesiredSchedule.FIRED -> "已触发"
                                    null -> "无待执行调度"
                                }, style = MaterialTheme.typography.bodyMedium, color = if (state == PowerStore.DesiredSchedule.BLOCKED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                                row.intent?.androidHint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                row.execution?.let { Text("最近执行：$it", style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                    CollapsibleSectionCard("只读系统诊断", "事件 ${records.size} 条 · DB v${PowerStore.VERSION}", defaultExpanded = false) {
                        StatusLine("正式事件", "${records.size} 条", false)
                        StatusLine("下一个事件序号", TemporalRecord.formatSeq(nextSequence), false)
                        StatusLine("已分配序号", "$identityCount 个（含退役）", false)
                        StatusLine("数据库版本", "v${PowerStore.VERSION} · ${PowerStore.DATABASE_NAME}", false)
                        StatusLine("视觉效果", if (effects.blur) "分层玻璃" else "简化实色界面", false)
                        StatusLine("减少动画", if (effects.reduceMotion) "已遵循系统设置" else "未启用", false)
                        records.filter { it.recurrence.isRepeating }.take(3).forEach { record ->
                            val next = RecurrenceEngine.nextOccurrence(record, System.currentTimeMillis())
                            StatusLine(
                                "重复 #${record.eventSeq}",
                                next?.let { "下一次 " + DraftForm.formatInstant(it.startMillis) } ?: "没有后续实例",
                                false
                            )
                        }
                    }
                }
            }
        }

        if (localAgreementOpen) {
            UserAgreementDialog(
                readOnly = true,
                onAccept = { localAgreementOpen = false },
                onDecline = { localAgreementOpen = false },
                onCloseReadOnly = { localAgreementOpen = false }
            )
        }
        if (localManualOpen) {
            UsageManualDialog(
                onDismiss = { localManualOpen = false },
                onReplayOnboarding = { localManualOpen = false; localOnboardOpen = true }
            )
        }
        if (localOnboardOpen) {
            GuidedOnboardingDialog(
                onFinish = {
                    OnboardingPrefs.completeOnboarding(appContext)
                    localOnboardOpen = false
                }
            )
        }

        Spacer(Modifier.height(104.dp))
    }
}

@Composable
private fun SettingsQuickTile(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsMenuGroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shadowElevation = 1.dp
    ) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun SettingsMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    iconBg: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "进入$title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    subtitle: String,
    defaultExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(defaultExpanded) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = skinCardShape(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开"
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                content()
            }
        }
    }
}

/** Placement-safe profile editor. The visual context never receives raw private preferences. */
@Composable
internal fun ProtectedProfileSection() {
    val appContext = LocalContext.current.applicationContext
    SectionCard("个人信息", "本机资料 · 不上传给 AI") {
        var displayName by remember {
            mutableStateOf(appContext.getSharedPreferences("powercal-profile", Context.MODE_PRIVATE)
                .getString("displayName", "").orEmpty())
        }
        Text("头像与云端资料将在皮肤系统完成后支持；个人资料不是日历业务数据。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = displayName,
            onValueChange = { if (it.length <= 80) displayName = it },
            label = { Text("你的名字（可选）") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedButton(onClick = {
            appContext.getSharedPreferences("powercal-profile", Context.MODE_PRIVATE).edit()
                .putString("displayName", displayName).apply()
        }) { Text("保存个人信息") }
    }


}

/** Credentials are rendered by this host-owned control; skins cannot read the value. */
@Composable
internal fun ProtectedAiSettingsSection() {
    val appContext = LocalContext.current.applicationContext
    var settings by remember { mutableStateOf(AiSettingsStore.load(appContext)) }
    var dirty by remember { mutableStateOf(false) }
    var consentRevision by remember { mutableIntStateOf(0) }
    var modelExpanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(
        "单一 AI",
        if (settings.configured) "已配置 · 模型 ${settings.model}" else "未配置"
    ) {
        Text(
            "描述计划，先生成待确认草稿；批量发布或丢弃需要一次性授权。" +
                "密钥保存在应用私有存储，不进入备份，也不会写入日志。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = { modelExpanded = !modelExpanded }) {
            Icon(if (modelExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            Text(if (modelExpanded) "收起模型配置" else "配置端点、模型与密钥")
        }
        if (modelExpanded) {
        OutlinedTextField(
            value = settings.endpoint,
            onValueChange = { settings = settings.copy(endpoint = it); dirty = true },
            label = { Text("端点 · https://api.example.com/v1") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = settings.model,
            onValueChange = { settings = settings.copy(model = it); dirty = true },
            label = { Text("模型名") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = settings.apiKey,
            onValueChange = { settings = settings.copy(apiKey = it); dirty = true },
            label = { Text("API Key") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("启用 AI", modifier = Modifier.weight(1f))
            Switch(
                checked = settings.enabled,
                onCheckedChange = { settings = settings.copy(enabled = it); dirty = true }
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("允许按次共享事件上下文", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "开启后，每次请求仍需单独选择是否共享，最多 60 条事件。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.shareContext,
                onCheckedChange = { settings = settings.copy(shareContext = it); dirty = true }
            )
        }
        if (consentRevision >= 0 && AiFileFallbackConsent.allowed(appContext, settings)) {
            TextButton(onClick = {
                AiFileFallbackConsent.revoke(appContext)
                consentRevision++
            }) { Text("撤销文件 AI 自动处理授权") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    AiSettingsStore.save(appContext, settings)
                    dirty = false
                },
                enabled = dirty
            ) { Text("保存") }
            OutlinedButton(
                onClick = {
                    AiSettingsStore.save(appContext, settings.copy(enabled = true))
                    settings = settings.copy(enabled = true)
                    dirty = false
                }
            ) { Text("保存并启用") }
        }
        }
        Text("聊天、OCR、ICS 和文档都从底部 AI 助手进入。日历变更在待处理确认，设置页只管理模型连接与隐私权限。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }


}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = skinCardShape(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

@Composable
private fun ToolRow(title: String, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = GlassShapes.chip,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String, warn: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(if (warn) Icons.Default.ErrorOutline else Icons.Default.CheckCircle, null, Modifier.size(20.dp),
            tint = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
