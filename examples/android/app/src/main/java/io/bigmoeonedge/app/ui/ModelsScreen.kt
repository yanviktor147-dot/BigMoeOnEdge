package io.bigmoeonedge.app.ui

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.bigmoeonedge.app.chat.asText
import io.bigmoeonedge.app.data.CatalogEntry
import io.bigmoeonedge.app.data.FileRole
import io.bigmoeonedge.app.data.LibraryRow
import io.bigmoeonedge.app.data.ModelDownloader
import io.bigmoeonedge.app.data.ModelManager
import io.bigmoeonedge.app.data.RowState
import io.bigmoeonedge.app.data.SafImport
import io.bigmoeonedge.app.data.label
import io.bigmoeonedge.app.data.libraryRows
import io.bigmoeonedge.app.engine.Engine
import io.bigmoeonedge.app.engine.LocalModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.bigmoeonedge.app.R

/** What a delete removes, asked before it happens: by the server for its own directory, by the app elsewhere. */
private data class DeleteTarget(val title: String, val files: List<File>, val serverName: String?)

/**
 * Models: one list of what is on the phone and what the catalog offers, merged by file
 * (docs/screens.md, "Models"; data/Library.kt), each row with its one state and primary action;
 * then the ways to add to it: a Hugging Face repository, a direct link, a file on the phone. The
 * server lists every place a model can sit; the app does the transfers. Loading is one tap; with
 * auto-plan on, the engine measures the phone and chooses the run before it loads.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(modifier: Modifier = Modifier, onOpenChat: () -> Unit = {}) {
    val context = LocalContext.current
    val words = remember(context) { context.asText() }
    val engine by Engine.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var progress by remember { mutableStateOf<Map<String, ModelDownloader.Progress>>(emptyMap()) }
    // Why a file's last download ended, by file name: its row says so until it is started again.
    var failed by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var refreshKey by remember { mutableStateOf(0) }
    var deleteTarget by remember { mutableStateOf<DeleteTarget?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var importFrac by remember { mutableStateOf(-1f) }
    var otherOpen by rememberSaveable { mutableStateOf(false) }
    var whereOpen by rememberSaveable { mutableStateOf(false) }
    // The entry the person just started: its row is scrolled to, now and again when it lands.
    var focusId by rememberSaveable { mutableStateOf("") }

    fun say(msg: String) = scope.launch { snackbar.showSnackbar(msg) }

    // The server lists every place a model can sit; a refresh asks it again.
    LaunchedEffect(refreshKey, engine.serverUp) {
        Engine.refreshModels()
    }
    // Follow the app's own downloads: a landed one is finalized before it is reported.
    LaunchedEffect(Unit) {
        ModelDownloader.events(context).collect { ev ->
            when (ev) {
                is ModelDownloader.Event.InFlight -> progress = ev.downloads
                is ModelDownloader.Event.Completed -> refreshKey++
                // The server lists the .part it left, so the row offers Resume with its bytes.
                is ModelDownloader.Event.Failed -> { failed = failed + (ev.name to ev.reason); say("${ev.name}: ${ev.reason}"); refreshKey++ }
            }
        }
    }
    // Text a coroutine reports has no composition to read resources from: it is read here, once.
    val msgImportFailed = stringResource(R.string.err_import_failed)
    val msgLoadFailed = stringResource(R.string.err_load_failed)
    val msgDeletePartialFailed = stringResource(R.string.err_delete_partial_failed)
    val msgForgetFailed = stringResource(R.string.err_forget_failed)
    val msgDownloadStartFailed = stringResource(R.string.err_download_start_failed)
    val msgDeleteFailed = stringResource(R.string.err_delete_failed)
    val msgEntryMissing = stringResource(R.string.err_entry_missing, "%1\$s")
    val msgCouldNotDelete = stringResource(R.string.snack_could_not_delete, "%1\$s")
    val msgImporting = stringResource(R.string.importing)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importStatus = msgImporting
        importFrac = -1f
        scope.launch {
            SafImport.importGguf(context, uri, words) { copied, total ->
                importFrac = if (total > 0) (copied.toFloat() / total).coerceIn(0f, 1f) else -1f
            }.onSuccess { importStatus = null; refreshKey++ }
                .onFailure { importStatus = null; say(it.message ?: msgImportFailed) }
        }
    }

    /** Start an entry's download, the app's own transfer; a refusal (no space) is thrown to the caller. */
    suspend fun startEntry(e: CatalogEntry) {
        withContext(Dispatchers.IO) { ModelDownloader.enqueueEntry(context, e) }.getOrThrow()
        failed = failed - e.fileNames()
        focusId = e.id
    }
    fun download(e: CatalogEntry) = scope.launch {
        runCatching { startEntry(e) }.onFailure { say("${e.title}: ${it.message ?: msgDownloadStartFailed}") }
    }
    // A model added from a repository or a link is a catalog entry like the others, downloaded in the
    // same breath; a download that does not start throws back to the card that asked.
    val added: suspend (String) -> Unit = { id ->
        val e = Engine.state.value.models?.catalog?.firstOrNull { it.id == id }
            ?: error(String.format(msgEntryMissing, id))
        startEntry(e)
    }

    val models = engine.models
    val loadedPath = engine.info?.model?.path
    // Projectors and draft heads (by their headers) are no model to load: listed apart, after the models.
    val (localModels, companions) = remember(models) { FileRole.split(models?.local.orEmpty()) { it.role } }
    val rows = remember(models, progress.keys, loadedPath) { models?.let { libraryRows(it, localModels, progress.keys, loadedPath) }.orEmpty() }
    val yours = rows.filter { !it.suggested }
    val suggested = rows.filter { it.suggested }
    // A pasted link the app downloads by itself has no catalog entry: its transfer is shown on its own.
    val catalogNames = models?.catalog.orEmpty().flatMap { it.fileNames() }.toSet()
    val strays = progress.filterKeys { it !in catalogNames }
    // Nothing here and nothing coming: the screen is the three steps to a first model.
    val empty = models != null && yours.isEmpty() && companions.isEmpty() && strays.isEmpty()
    val canLoad = engine.serverUp && !engine.loading

    fun askDelete(title: String, m: LocalModel, serverName: String?) {
        val files = m.files.map(::File)
        // The server deletes in its own directory; elsewhere the app deletes what it may write.
        if (serverName != null || ModelManager.canDelete(files)) deleteTarget = DeleteTarget(title, files, serverName)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.models)) },
                navigationIcon = { Box(Modifier.padding(start = 16.dp)) { BrandMark(wordmark = false) } },
                actions = { TextButton(shape = Corner, colors = shellActionColors(), onClick = { requestSharedStorageAccess(context); refreshKey++ }) { Text(stringResource(R.string.refresh)) } },
                colors = shellTopBarColors(),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EngineDown(engine)
            if (engine.info?.state == "error") {
                Text(stringResource(R.string.last_load_failed, engine.info?.error.orEmpty()), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }
            if (engine.loading) {
                // Seconds since the load began, so a long load reads as progress rather than as a hang.
                // Counted from the engine's own start time, not this screen's: leaving and coming back
                // used to restart the count at zero.
                var now by remember { mutableStateOf(System.currentTimeMillis()) }
                LaunchedEffect(engine.loadStartedAt) {
                    while (true) {
                        now = System.currentTimeMillis()
                        delay(1000)
                    }
                }
                val elapsed = if (engine.loadStartedAt > 0) ((now - engine.loadStartedAt) / 1000).toInt().coerceAtLeast(0) else 0
                val planning = engine.info?.state == "planning"
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(stringResource(if (planning) R.string.measuring_phone_then_loading else R.string.loading_model) + " · $elapsed s", fontSize = 13.sp)
                }
                if (planning) PlanProgressCard(engine.planProgress)
            }
            engine.info?.model?.let { m ->
                // A model opened from outside the listed places has no row to carry these.
                if (rows.none { it.state == RowState.LOADED }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.loaded_model, m.name), fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(shape = Corner, onClick = { scope.launch { Engine.unload() } }) { Text(stringResource(R.string.unload)) }
                        TextButton(shape = Corner, onClick = onOpenChat) { Text(stringResource(R.string.go_chat)) }
                    }
                }
            }

            val rowView: @Composable (LibraryRow) -> Unit = { r ->
                ModelRow(
                    r,
                    progress = r.entry?.let { ModelDownloader.entryProgress(context, it, progress) },
                    failure = r.entry?.files?.firstNotNullOfOrNull { failed[it.name] }?.takeIf { r.state != RowState.DOWNLOADING },
                    modelsDir = models?.modelsDir.orEmpty(),
                    followed = r.entry != null && r.entry.id == focusId,
                    canLoad = canLoad,
                    onLoad = { path -> scope.launch { Engine.load(path).onFailure { say(it.message ?: msgLoadFailed) } } },
                    onUnload = { scope.launch { Engine.unload() } },
                    onOpenChat = onOpenChat,
                    onDownload = { download(it) },
                    onCancel = { e ->
                        scope.launch {
                            withContext(Dispatchers.IO) { ModelDownloader.cancelEntry(context, e) }
                            refreshKey++ // the kept .part turns the row into Resume
                        }
                    },
                    onDeletePartial = { e -> scope.launch { Engine.deletePartial(e.id).onFailure { say(it.message ?: msgDeletePartialFailed) } } },
                    onDelete = r.local?.takeIf { m -> r.deleteName != null || ModelManager.canDelete(m.files.map(::File)) }?.let { m -> { askDelete(r.title, m, r.deleteName) } },
                    onForget = { e -> scope.launch { Engine.removeAdded(e.id).onFailure { say(it.message ?: msgForgetFailed) } } },
                )
            }

            when {
                models == null -> Text(stringResource(R.string.waiting_engine), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                empty -> {
                    Section(stringResource(R.string.get_first_model))
                    Steps(
                        listOf(
                            stringResource(R.string.step_find_model),
                            stringResource(R.string.step_check_fits),
                            stringResource(R.string.step_download_load),
                        ),
                    )
                    HuggingFaceSection(onAdded = added)
                    if (suggested.isNotEmpty()) {
                        Text(stringResource(R.string.or_start_from_suggestion), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        suggested.forEach { r ->
                            val e = r.entry ?: return@forEach
                            OutlinedButton(shape = Corner, onClick = { download(e) }, modifier = Modifier.fillMaxWidth()) {
                                val quant = if (e.quant.isNotEmpty()) stringResource(R.string.fmt_in_parens, e.quant) else ""
                                Text(joined(stringResource(R.string.download_entry, e.title), quant) + ", " + gbText(e.bytes), maxLines = 2)
                            }
                        }
                    }
                    Text(stringResource(R.string.or_direct_link_gguf), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    LinkImport(onAdded = { e -> startEntry(e) })
                    OutlinedButton(shape = Corner, onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.or_pick_gguf_phone)) }
                }
                else -> {
                    // Finding a model is what a person comes here for once they have one: first, above the list.
                    Section(stringResource(R.string.get_another_model))
                    HuggingFaceSection(onAdded = added)
                    HorizontalDivider()
                    Section(stringResource(R.string.models_2))
                    yours.forEach { rowView(it) }
                    strays.forEach { (name, p) -> DownloadProgress(p, onCancel = { ModelDownloader.cancel(context, name) }) }
                    if (companions.isNotEmpty()) {
                        Hint(pluralStringResource(R.plurals.companion_files, companions.size, companions.size))
                        companions.forEach { m ->
                            CompanionRow(m, onDelete = m.takeIf { serverDeleteName(it, models.modelsDir) != null || ModelManager.canDelete(it.files.map(::File)) }
                                ?.let { { askDelete(m.name, m, serverDeleteName(m, models.modelsDir)) } })
                        }
                    }
                    if (suggested.isNotEmpty()) {
                        Section(stringResource(R.string.suggested))
                        suggested.forEach { rowView(it) }
                    }
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.any_other_model), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        TextButton(shape = Corner, onClick = { otherOpen = !otherOpen }) { Text(stringResource(if (otherOpen) R.string.hide else R.string.show)) }
                    }
                    if (otherOpen) {
                        Hint(stringResource(R.string.direct_link_gguf_or))
                        LinkImport(onAdded = { e -> startEntry(e) })
                        OutlinedButton(shape = Corner, onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pick_file)) }
                    }
                }
            }
            importStatus?.let { st ->
                Text(st, fontSize = 12.sp)
                if (importFrac >= 0f) LinearProgressIndicator(progress = { importFrac }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }

            models?.let { m ->
                Text(
                    (if (whereOpen) "v" else ">") + "  " + stringResource(R.string.where_models_live),
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().clickable { whereOpen = !whereOpen }.padding(vertical = 4.dp),
                )
                if (whereOpen) {
                    Hint(stringResource(R.string.downloads_imports_land_app))
                    Text(m.modelsDir, fontFamily = CodeFont, fontSize = 11.sp)
                    if (m.scanDirs.isNotEmpty()) {
                        Hint(stringResource(R.string.also_listed_loaded_place))
                        m.scanDirs.forEach { Text(it, fontFamily = CodeFont, fontSize = 11.sp) }
                    }
                    Hint(ModelManager.pushHint(words))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    deleteTarget?.let { t ->
        val isLoaded = t.files.any { it.absolutePath == loadedPath }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete_title, t.title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isLoaded) Text(stringResource(R.string.model_loaded_unload_first), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    t.files.forEach { f -> Text("${f.name}  ·  " + gbText(f.length()), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    shape = Corner,
                    onClick = {
                        scope.launch {
                            val name = t.serverName
                            if (name != null) {
                                Engine.deleteLocal(name).onFailure { say(it.message ?: msgDeleteFailed) }
                            } else {
                                val kept = withContext(Dispatchers.IO) { t.files.filter { it.exists() && !it.delete() } }
                                if (kept.isNotEmpty()) say(String.format(msgCouldNotDelete, kept.joinToString { it.name }))
                            }
                            deleteTarget = null
                            refreshKey++
                        }
                    },
                    enabled = !isLoaded,
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(shape = Corner, onClick = { deleteTarget = null }) { Text(stringResource(R.string.keep)) } },
        )
    }
}

/** The listing's name for a model the server's own directory holds (`folder/name`), or null elsewhere. */
private fun serverDeleteName(m: LocalModel, modelsDir: String): String? =
    if (m.dir == modelsDir) (if (m.folder.isNotEmpty()) "${m.folder}/${m.name}" else m.name) else null

@Composable
private fun Section(title: String) {
    Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
}

/** Numbered steps, one line each. */
@Composable
fun Steps(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEachIndexed { i, s ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${i + 1}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                Text(s, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun stateColour(s: RowState) = when (s) {
    RowState.AVAILABLE -> MaterialTheme.colorScheme.onSurfaceVariant
    RowState.DOWNLOADING -> MaterialTheme.colorScheme.primary
    RowState.PARTIAL -> warnColor()
    RowState.ON_DEVICE, RowState.LOADED -> okColor()
    RowState.INCOMPLETE -> MaterialTheme.colorScheme.error
}

/**
 * One row of the list: what it is, its state, what that state shows (progress, what is here of the
 * whole), and the one primary action for it, with Delete or Forget beside it where they apply.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ModelRow(
    r: LibraryRow,
    progress: ModelDownloader.Progress?,
    /** Why the last download of it ended, shown on the row; null while none failed. */
    failure: String?,
    modelsDir: String,
    followed: Boolean,
    canLoad: Boolean,
    onLoad: (String) -> Unit,
    onUnload: () -> Unit,
    onOpenChat: () -> Unit,
    onDownload: (CatalogEntry) -> Unit,
    onCancel: (CatalogEntry) -> Unit,
    onDeletePartial: (CatalogEntry) -> Unit,
    onDelete: (() -> Unit)?,
    onForget: (CatalogEntry) -> Unit,
) {
    val context = LocalContext.current
    val words = remember(context) { context.asText() }
    val e = r.entry
    val m = r.local
    val bring = remember { BringIntoViewRequester() }
    // The followed row is scrolled to when it is started and again when it changes state (lands, fails).
    LaunchedEffect(followed, r.state) { if (followed) runCatching { bring.bringIntoView() } }
    val edge = if (followed || r.state == RowState.LOADED) tokens.accent else tokens.line
    Column(
        Modifier.fillMaxWidth().bringIntoViewRequester(bring).shadow(1.dp, Corner).background(tokens.surface, Corner).border(1.dp, edge, Corner).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Chip(r.state.label(words), stateColour(r.state))
        }
        val size = m?.bytes ?: e?.bytes ?: 0
        Text(
            listOfNotNull(
                e?.quant?.ifEmpty { null },
                gbText(size),
                m?.arch?.ifEmpty { null },
                // How it runs is the header's to say: nothing while shards are missing or it is unread.
                m?.takeIf { it.complete && it.arch.isNotEmpty() }?.let { if (it.streamable) stringResource(R.string.streams) else stringResource(R.string.not_a_moe_streams) },
                m?.takeIf { r.state == RowState.INCOMPLETE || r.state == RowState.PARTIAL }?.let { stringResource(R.string.shards_here, it.files.size, it.shards) }
                    ?: m?.shards?.takeIf { it > 1 }?.let { stringResource(R.string.shards_count, it) },
                m?.name?.takeIf { it != r.title },
                m?.folder?.ifEmpty { null }?.let { stringResource(R.string.in_folder, it) },
                m?.dir?.takeIf { it.isNotEmpty() && it != modelsDir }?.let { stringResource(R.string.in_folder, it) },
                e?.added?.takeIf { it }?.let { stringResource(R.string.added_badge) },
            ).joinToString(" · "),
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (m == null && e != null && e.blurb.isNotEmpty()) Text(e.blurb, fontSize = 12.sp)
        when {
            r.state == RowState.DOWNLOADING && progress != null -> DownloadProgress(progress, onCancel = null, showName = false)
            r.state == RowState.PARTIAL && e != null && e.bytes > 0 -> {
                LinearProgressIndicator(progress = { (e.received.toFloat() / e.bytes).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (failure != null) Text(stringResource(R.string.download_failed, failure), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                r.state == RowState.LOADED && m != null -> {
                    OutlinedButton(shape = Corner, onClick = { onLoad(m.path) }, enabled = canLoad) { Text(stringResource(R.string.reload)) }
                    OutlinedButton(shape = Corner, onClick = onUnload) { Text(stringResource(R.string.unload)) }
                    Button(shape = Corner, colors = primaryButtonColors(), onClick = onOpenChat) { Text(stringResource(R.string.go_chat)) }
                }
                r.state == RowState.ON_DEVICE && m != null -> Button(shape = Corner, colors = primaryButtonColors(), onClick = { onLoad(m.path) }, enabled = canLoad) { Text(stringResource(R.string.load)) }
                r.state == RowState.DOWNLOADING && e != null -> OutlinedButton(shape = Corner, onClick = { onCancel(e) }) { Text(stringResource(R.string.cancel)) }
                e != null && r.state in setOf(RowState.AVAILABLE, RowState.PARTIAL, RowState.INCOMPLETE) -> {
                    Button(shape = Corner, colors = primaryButtonColors(), onClick = { onDownload(e) }) {
                        Text(if (e.partial) resumeText(e.received, e.bytes) else stringResource(R.string.download), maxLines = 1, softWrap = false)
                    }
                    if (e.partial) TextButton(shape = Corner, onClick = { onDeletePartial(e) }) { Text(stringResource(R.string.delete_partial)) }
                }
            }
            if (onDelete != null && r.state != RowState.LOADED && r.state != RowState.DOWNLOADING) {
                TextButton(shape = Corner, onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            }
            if (e != null && e.added && r.state != RowState.DOWNLOADING) {
                TextButton(shape = Corner, onClick = { onForget(e) }) { Text(stringResource(R.string.forget)) }
            }
        }
    }
}

/** A file that goes with a model and is not one (a projector, a draft head): what it is, and Delete. */
@Composable
private fun CompanionRow(m: LocalModel, onDelete: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m.name, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Hint(listOfNotNull(stringResource(FileRole.labelRes(m.role)), gbText(m.bytes), m.arch.ifEmpty { null }, m.folder.ifEmpty { null }?.let { stringResource(R.string.in_folder, it) }).joinToString(" · "))
        }
        if (onDelete != null) TextButton(shape = Corner, onClick = onDelete) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * Any other model: a direct https link to a gguf, or to any shard of a split set. The server makes it
 * a catalog entry (`POST /api/models/url`), and [onAdded] downloads its files the way every entry is
 * downloaded here, with resume and one progress bar over the set. A link the server refuses (not a
 * gguf link, a host that answered with an error, sizes that took too long) shows the server's reason.
 */
@Composable
private fun LinkImport(onAdded: suspend (CatalogEntry) -> Unit) {
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    // Text a coroutine reports is read here, once, where a composition can reach resources.
    val msgStartFailed = stringResource(R.string.err_download_start_failed)
    val msgRefused = stringResource(R.string.err_link_refused)
    fun add() = scope.launch {
        busy = true
        error = ""
        Engine.addUrl(url.trim()).fold(
            onSuccess = { e -> runCatching { onAdded(e) }.onSuccess { url = "" }.onFailure { error = it.message ?: msgStartFailed } },
            onFailure = { error = it.message ?: msgRefused },
        )
        busy = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val canAdd = url.isNotBlank() && !busy
        val focus = LocalFocusManager.current
        OutlinedTextField(
            value = url, onValueChange = { url = it },
            label = { Text("https://…/model.gguf") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (canAdd) { focus.clearFocus(); add() } }),
        )
        Button(shape = Corner, colors = primaryButtonColors(), onClick = { add() }, enabled = canAdd, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) stringResource(R.string.checking_link) else stringResource(R.string.download))
        }
        Hint(stringResource(R.string.link_one_file_or))
        if (error.isNotEmpty()) Text(error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun DownloadProgress(p: ModelDownloader.Progress, onCancel: (() -> Unit)?, showName: Boolean = true) {
    val pct = if (p.totalBytes > 0) (p.downloadedBytes.toFloat() / p.totalBytes).coerceIn(0f, 1f) else null
    if (showName) Text(p.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
        when {
            p.state == ModelDownloader.State.PAUSED -> p.reason ?: stringResource(R.string.paused)
            pct != null -> stringResource(R.string.fmt_progress_pct, (pct * 100).toInt(), p.downloadedBytes shr 20, p.totalBytes shr 20)
            p.downloadedBytes > 0 -> stringResource(R.string.fmt_mib, p.downloadedBytes shr 20)
            else -> stringResource(R.string.starting)
        },
        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    if (pct != null) LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
    else LinearProgressIndicator(Modifier.fillMaxWidth())
    onCancel?.let { cb -> TextButton(shape = Corner, onClick = cb) { Text(stringResource(R.string.cancel)) } }
}

/**
 * Request all-files access, needed only by the dev flavor to scan device storage for adb-pushed
 * models. Called on an explicit user action (Refresh), never at startup. No-op on the Play flavor
 * and when access is already granted.
 */
fun requestSharedStorageAccess(context: android.content.Context) {
    if (!io.bigmoeonedge.app.BuildConfig.SHARED_STORAGE) return
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
        runCatching {
            context.startActivity(
                android.content.Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    android.net.Uri.parse("package:${context.packageName}"),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

/**
 * Whether a folder outside the app's own storage cannot be listed without all-files access: from
 * Android 11 the system hides, from such a folder's listing, every file this app did not create,
 * while the folder itself stays readable — so a model that searched it reports an empty folder
 * (agent_tools.h). Asked of the path itself, since that is what the person typed.
 */
fun outsideAppStorageNeedsAllFiles(context: android.content.Context, path: String): Boolean {
    if (!io.bigmoeonedge.app.BuildConfig.SHARED_STORAGE) return false
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return false
    if (android.os.Environment.isExternalStorageManager()) return false
    val shared = android.os.Environment.getExternalStorageDirectory()?.absolutePath ?: return false
    val asked = path.trim()
    if (!asked.startsWith(shared)) return false
    val own = context.getExternalFilesDir(null)?.absolutePath ?: return true
    return !asked.startsWith(own)
}
