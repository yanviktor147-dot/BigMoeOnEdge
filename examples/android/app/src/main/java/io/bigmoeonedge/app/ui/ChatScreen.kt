package io.bigmoeonedge.app.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.bigmoeonedge.app.R
import io.bigmoeonedge.app.chat.Chat
import io.bigmoeonedge.app.chat.ConversationSummary
import io.bigmoeonedge.app.chat.ImageAttachments
import io.bigmoeonedge.app.chat.ItemReducer
import io.bigmoeonedge.app.chat.ConversationStatus
import io.bigmoeonedge.app.chat.Prefill
import io.bigmoeonedge.app.chat.Words
import io.bigmoeonedge.app.chat.asText
import io.bigmoeonedge.app.engine.ApiException
import io.bigmoeonedge.app.engine.Decide
import io.bigmoeonedge.app.engine.Decisions
import io.bigmoeonedge.app.engine.Engine
import io.bigmoeonedge.app.engine.contextWarning
import io.bigmoeonedge.app.engine.planFigures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes

/** Where the chat's error cards and an answer's figures lead: the other screens. */
data class ChatNav(
    val openModels: () -> Unit,
    val openSetting: (String) -> Unit,
    val openPlan: () -> Unit = {},
    val openMetrics: () -> Unit = {},
)

/**
 * The chat: the conversations (the server's, docs/agent.md; plain chat on a phone) in a drawer;
 * the open one in the middle as its messages; the composer at the bottom where a thumb reaches it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(modifier: Modifier = Modifier, nav: ChatNav) {
    val chat by Chat.state.collectAsStateWithLifecycle()
    val engine by Engine.state.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<ConversationSummary?>(null) }
    var renaming by remember { mutableStateOf<ConversationSummary?>(null) }
    var showSystem by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Chat.refreshConversations() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            // The drawer is the shell: ink, its words on-shell, the open conversation's row lit.
            ModalDrawerSheet(drawerContainerColor = tokens.shell, drawerContentColor = tokens.onShell) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { BrandMark() }
                    FilledTonalButton(
                        onClick = { Chat.newConversation(); scope.launch { drawer.close() } }, shape = Corner,
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = tokens.shellHi, contentColor = tokens.onShell),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.new_chat))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = tokens.shellHi)
                Text(
                    stringResource(R.string.conversations), style = MaterialTheme.typography.titleSmall, color = tokens.onShellMuted,
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                )
                val stamp = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }
                if (chat.conversations.isEmpty()) {
                    Text(
                        stringResource(R.string.none_yet),
                        style = MaterialTheme.typography.bodySmall, color = tokens.onShellMuted,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    )
                }
                val rowColours = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = tokens.shellHi,
                    unselectedContainerColor = Color.Transparent,
                    selectedTextColor = tokens.onShell,
                    unselectedTextColor = tokens.onShell,
                    selectedBadgeColor = tokens.onShellMuted,
                    unselectedBadgeColor = tokens.onShellMuted,
                )
                LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    items(chat.conversations, key = { it.id }) { c ->
                        var menu by remember { mutableStateOf(false) }
                        NavigationDrawerItem(
                            colors = rowColours,
                            selected = c.id == chat.open?.id,
                            onClick = { Chat.open(c.id); scope.launch { drawer.close() } },
                            label = {
                                Column {
                                    Text(c.title.ifEmpty { stringResource(R.string.new_chat) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val meta = c.updated.takeIf { it > 0 }?.let { stamp.format(Date(it)) }.orEmpty()
                                        Text(meta, fontSize = 11.sp, color = tokens.onShellMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                        ConversationStateChip(c.state)
                                    }
                                }
                            },
                            badge = {
                                Box {
                                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more), tint = tokens.onShellMuted) }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; renaming = c })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; confirmDelete = c })
                                    }
                                }
                            },
                        )
                    }
                }
            }
        },
    ) {
        Column(modifier.fillMaxSize()) {
            TopAppBar(
                // The open conversation's title (the drawer is closed on a phone), and while it is
                // answered the model writing it, in small words under it (#803). No status words: the
                // status line over the bottom bar says what the engine does (one rule with the web UI).
                title = { ChatTitle(chat.open?.title, if (chat.running || chat.sending) engine.info?.model?.label else null) },
                navigationIcon = {
                    IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.conversations)) }
                },
                actions = {
                    IconButton(onClick = { showSystem = true }) { Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.system_prompt)) }
                    if (chat.open != null) {
                        IconButton(onClick = { Chat.newConversation() }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_chat)) }
                    }
                },
                colors = shellTopBarColors(),
            )
            Transcript(Modifier.weight(1f), nav)
            Composer()
        }
    }

    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_conversation)) },
            text = { Text(stringResource(R.string.fmt_chat_removed, c.title.ifEmpty { stringResource(R.string.new_chat) })) },
            confirmButton = { TextButton(onClick = { Chat.delete(c.id); confirmDelete = null }) { Text(stringResource(R.string.delete), color = tokens.err) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showSystem) SystemPromptDialog(chat.open?.id, chat.system) { showSystem = false }
    renaming?.let { c ->
        var title by remember(c.id) { mutableStateOf(c.title) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { Chat.rename(c.id, title.trim()); renaming = null }, enabled = title.isNotBlank()) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The system prompt of conversation [id] (#625), or of the new chat when [id] is null: the person's
 * own, written here, and what the model reads before the conversation, exactly as the next message
 * sends it. Without a folder the person's text is all the model gets, as in llama.cpp's web UI.
 */
@Composable
private fun SystemPromptDialog(id: String?, current: String, onDismiss: () -> Unit) {
    var prompt by remember(id) { mutableStateOf<io.bigmoeonedge.app.engine.SystemPrompt?>(null) }
    var own by remember(id) { mutableStateOf(current) }
    var error by remember(id) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val ctx = LocalContext.current
    LaunchedEffect(id, reload) {
        if (id == null) return@LaunchedEffect
        Engine.systemPrompt(id).onSuccess {
            prompt = it
            own = it.own
        }.onFailure { error = ctx.getString(R.string.could_not_read_system_prompt, it.message.orEmpty()) }
    }
    val p = prompt
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.system_prompt)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p?.external == true) {
                    Text(stringResource(R.string.conversation_runs_another_agent), fontSize = 13.sp)
                } else {
                    Text(
                        stringResource(R.string.system_prompt_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = own,
                        onValueChange = { own = it },
                        enabled = !saving,
                        placeholder = { Text(stringResource(R.string.example_answer_briefly_plain)) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 10,
                    )
                    if (error.isNotEmpty()) Text(error, fontSize = 13.sp, color = warnColor())
                    if (p != null && p.added.isNotEmpty()) {
                        Text(stringResource(R.string.what_model_reads_with), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(p.added, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    p?.tokens?.let {
                        Text(pluralStringResource(R.plurals.tokens_of_context, it, it), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            if (p?.external != true) {
                TextButton(enabled = own != current && !saving, onClick = {
                    saving = true
                    error = ""
                    Chat.setSystem(own) { ok ->
                        saving = false
                        when {
                            !ok -> error = ctx.getString(R.string.could_not_save_system_prompt, Chat.state.value.error.orEmpty())
                            id == null -> onDismiss()
                            else -> reload++
                        }
                    }
                }) { Text(stringResource(R.string.save)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun ConversationStateChip(state: String) {
    when (state) {
        ConversationSummary.STATE_RUNNING -> Chip("running", tokens.accentInk)
        ConversationSummary.STATE_ERROR -> Chip("error", tokens.err)
    }
}

@Composable
private fun Transcript(modifier: Modifier, nav: ChatNav) {
    val chat by Chat.state.collectAsStateWithLifecycle()
    val decision by Decisions.state.collectAsStateWithLifecycle()
    // Only the context advice, not every token event: the transcript is the heaviest thing on screen.
    val ctxAdvice by remember { Engine.state.map { contextWarning(it.info?.model, it.params) }.distinctUntilChanged() }.collectAsStateWithLifecycle(null)
    // The rate the plan predicts for the loaded model, read against each answer's own.
    val expectedTokS by remember {
        Engine.state.map { s -> s.plan?.takeIf { it.available && it.error.isEmpty() }?.let { planFigures(it).predictedTokS } }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null)
    val listState = rememberLazyListState()
    val shown = chat.items
    val againOn = remember(shown) { ItemReducer.answerAgainOn(shown) }
    val working = chat.running && shown.lastOrNull()?.streaming != true
    val total = shown.size + (if (working || chat.sending) 1 else 0) + (if (decision != null) 1 else 0) + (if (chat.error != null) 1 else 0)
    val lastText = chat.items.lastOrNull()?.let { it.text.length + it.reasoning.length } ?: 0

    // Follow the tail only while the person is parked at the bottom: scrolling back to re-read a
    // long answer must not fight a per-token scroll command.
    var followTail by remember { mutableStateOf(true) }
    val atBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last == null || (last.index == info.totalItemsCount - 1 && last.offset + last.size <= info.viewportEndOffset)
        }
    }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) followTail = false }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling -> if (!scrolling) followTail = atBottom }
    }
    LaunchedEffect(total, lastText, followTail) {
        if (followTail && total > 0) runCatching { listState.scrollToItem(total - 1, Int.MAX_VALUE) }
    }

    Box(modifier.fillMaxWidth()) {
        if (chat.opening) {
            LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
        val empty = shown.isEmpty() && decision == null && chat.error == null && !chat.sending && !chat.opening
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown) { item ->
                ItemView(
                    item, answerAgain = item.id == againOn, running = chat.running || chat.sending,
                    figures = chat.figures[item.id], expectedTokS = expectedTokS, nav = nav,
                )
            }
            if (working || chat.sending) {
                item(key = "working") { WaitingRow(chat.sending, chat.prefill) }
            }
            decision?.let { d -> item(key = "decision") { DecisionCard(d, nav.openModels) } }
            chat.error?.let { err ->
                item(key = "error") {
                    ErrorCard(err, chat.errorCode, ctxAdvice?.let { it.nCtx to (it.key to it.label) }, nav)
                }
            }
        }
        // Drawn over the (empty) list, so the questions to try take the taps.
        if (empty) EmptyChat(chat.unsupported)
        if (!followTail && !atBottom && total > 0) {
            val scope = rememberCoroutineScope()
            FilledTonalButton(
                shape = Corner,
                onClick = { scope.launch { listState.animateScrollToItem(total - 1, Int.MAX_VALUE) } },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) { Text(stringResource(R.string.jump_latest)) }
        }
    }
}

/**
 * The empty conversation: the logo on a white sheet over the seal's yellow rule, the status in words
 * under it (when all is ready, the promise that nothing leaves the phone), and the question.
 */
@Composable
private fun EmptyChat(unsupported: Boolean) {
    val engine by Engine.state.collectAsStateWithLifecycle()
    val chat by Chat.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (unsupported) {
            Text(stringResource(R.string.engine_keeps_no_conversations), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.chat_server_unsupported),
                style = MaterialTheme.typography.bodyMedium, color = tokens.muted, textAlign = TextAlign.Center,
            )
            return@Column
        }
        val status = rememberConversationStatus()
        Surface(color = tokens.surface, shape = SheetCorner, shadowElevation = SheetElevation) {
            // As wide as the logo: the rule fills the sheet, and the sheet does not fill the screen.
            Column(Modifier.width(IntrinsicSize.Min), horizontalAlignment = Alignment.CenterHorizontally) {
                StatusLogo(status.mood, 64.dp, Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 11.dp))
                Box(Modifier.fillMaxWidth().height(3.dp).background(tokens.seal))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(status.text), style = MaterialTheme.typography.bodyLarge, fontWeight = LabelWeight, color = statusColour(status.mood),
            textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(20.dp))
        Text(stringResource(Words.WELCOME), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(Words.WELCOME_LINE), style = MaterialTheme.typography.bodyLarge, color = tokens.muted, textAlign = TextAlign.Center)
        // Questions to try, once a model can answer them: each is sent as it reads.
        if (engine.ready && !chat.sending && !chat.running) {
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Words.TRIES.forEach { q ->
                    // The question is sent as it reads, so one string serves both.
                    val asked = stringResource(q)
                    Surface(
                        color = tokens.surface, shape = Corner, border = BorderStroke(1.dp, tokens.line), shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().clip(Corner).clickable { Chat.send(asked) },
                    ) {
                        Text(asked, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
                    }
                }
            }
        }
    }
    }
}

/** Why a send or a run failed, decided on by its code; the fix sits beside it. */
@Composable
private fun ErrorCard(err: String, code: String, ctx: Pair<Int, Pair<String, String>>?, nav: ChatNav) {
    BmoeCard(colour = tokens.errTint, padding = 12.dp) {
        Text(err, color = tokens.text, style = MaterialTheme.typography.bodyMedium)
        val contextFull = code == ApiException.CODE_CONTEXT_FULL
        if (contextFull) {
            Text(
                if (ctx == null) stringResource(R.string.context_filled)
                else stringResource(R.string.fmt_context_filled_of, ctx.first),
                style = MaterialTheme.typography.bodySmall, color = tokens.muted,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            when {
                contextFull -> {
                    if (ctx != null) TextButton(onClick = { nav.openSetting(ctx.second.first) }) { Text(stringResource(R.string.fmt_raise, ctx.second.second)) }
                    TextButton(onClick = { Chat.newConversation() }) { Text(stringResource(R.string.new_chat)) }
                }
                code == ApiException.CODE_NO_MODEL -> TextButton(onClick = nav.openModels) { Text(stringResource(R.string.models)) }
            }
            TextButton(onClick = { Chat.clearError() }) { Text(stringResource(R.string.dismiss)) }
        }
    }
}

/** A decision's answer: every option with the probability the model put on it, the pick in bold. */
@Composable
private fun DecisionCard(d: io.bigmoeonedge.app.engine.DecisionUi, onOpenModels: () -> Unit) {
    BmoeCard(padding = 12.dp) {
        Text(stringResource(R.string.fmt_choose, d.question), style = MaterialTheme.typography.titleSmall)
        when {
            d.running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.reading_options), style = MaterialTheme.typography.bodySmall, color = tokens.muted)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { Decisions.stop() }) { Text(stringResource(R.string.stop)) }
            }
            d.error != null -> {
                Text(d.error, color = tokens.err, style = MaterialTheme.typography.bodySmall)
                if (d.errorCode == ApiException.CODE_NO_MODEL) TextButton(onClick = onOpenModels) { Text(stringResource(R.string.models)) }
            }
            else -> d.scores.forEachIndexed { i, c ->
                val picked = i == d.best
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${c.label}) ${c.text}", style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    LinearProgressIndicator(
                        progress = { c.prob.toFloat().coerceIn(0f, 1f) }, color = if (picked) tokens.accent else tokens.muted,
                        trackColor = tokens.surface2, modifier = Modifier.width(72.dp).height(6.dp),
                    )
                    Text(String.format(Locale.US, "%.0f%%", 100.0 * c.prob), style = FigureStyle, modifier = Modifier.width(40.dp))
                }
            }
        }
        if (d.metrics.isNotEmpty()) Text(d.metrics, style = CodeStyle.copy(fontSize = 11.sp), color = tokens.muted)
        if (!d.running) Row { Spacer(Modifier.weight(1f)); TextButton(onClick = { Decisions.dismiss() }) { Text(stringResource(R.string.dismiss)) } }
    }
}

/**
 * The composer: the live line while the engine works, then the images going with the next message,
 * the prompt and Send, or Stop while an answer is written. The "+" menu holds the other ways in: a
 * question with options to choose from, an image from the photos, a photo taken now.
 */
@Composable
private fun Composer() {
    val chat by Chat.state.collectAsStateWithLifecycle()
    val decision by Decisions.state.collectAsStateWithLifecycle()
    val engine by Engine.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Asking for all-files access leaves the app for Settings, so the answer comes back as a result,
    // not as a return value. On the way back the engine is restarted if the access was granted:
    // it reads isExternalStorageManager() only when its process starts, so until then the running
    // engine would keep hiding the folder's contents from every listing.
    val askAllFiles = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val granted = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R ||
            android.os.Environment.isExternalStorageManager()
        if (granted) Engine.restart(ctx)
    }
    var prompt by rememberSaveable { mutableStateOf("") }
    var choose by rememberSaveable { mutableStateOf(false) }
    var optionsText by rememberSaveable { mutableStateOf("") }
    // The images going with the next message, as the data URLs they will be sent as. Not saved
    // across a process death: a few photos are more than a saved state may hold.
    var images by remember { mutableStateOf(listOf<String>()) }
    var imageError by remember { mutableStateOf("") }
    // Where the camera writes: kept across the camera activity, which may have this one killed meanwhile.
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    // The agent's choices: its folder menu, its mode menu, and the dialog that adds a folder.
    var wsMenu by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    var addFolder by remember { mutableStateOf(false) }
    var pathText by rememberSaveable { mutableStateOf("") }
    var pathError by remember { mutableStateOf("") }

    // What this server offers a conversation, and the folders it knows: asked when the engine comes
    // up, so the chips are filled before the first message is written.
    LaunchedEffect(engine.serverUp) {
        if (engine.serverUp) {
            Chat.refreshCaps()
            Chat.refreshWorkspaces()
        }
    }

    // The bytes are read off the main thread (a photo is megabytes); the rules (how many, how
    // large, images only: the web composer's, in ImageAttachments) and every write of the screen's
    // state run on it. Of a pick with several refusals the first reason stays under the thumbnails,
    // and nothing past the count limit is read: the rule the three UIs share.
    fun attach(uris: List<Uri>, deleteAfter: Boolean = false) {
        if (uris.isEmpty()) return
        scope.launch {
            imageError = ""
            for (uri in uris) {
                if (images.size >= ImageAttachments.MAX_IMAGES) {
                    if (imageError.isEmpty()) imageError = ImageAttachments.accept(ImageAttachments.DEFAULT_MIME, 0, images.size, ctx.asText()).orEmpty()
                    if (deleteAfter) withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.delete(uri, null, null) } }
                    break
                }
                val (mime, bytes) = withContext(Dispatchers.IO) {
                    val mime = ctx.contentResolver.getType(uri)
                    val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { readUpTo(it, ImageAttachments.MAX_BYTES + 1) } }.getOrNull()
                    if (deleteAfter) runCatching { ctx.contentResolver.delete(uri, null, null) }
                    mime to bytes
                }
                val why = if (bytes == null) ctx.getString(R.string.could_not_read_image) else ImageAttachments.accept(mime, bytes.size.toLong(), images.size, ctx.asText())
                if (why != null) {
                    if (imageError.isEmpty()) imageError = why
                    continue
                }
                images = images + ImageAttachments.dataUrl(mime, bytes!!)
            }
        }
    }

    // The system photo picker: several at once, image types only, and no storage permission.
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ImageAttachments.MAX_IMAGES)) { uris ->
        attach(uris)
    }
    // The camera app writes into this app's cache through the FileProvider; the bytes are read
    // into the message and the file dropped. The contract needs no CAMERA permission.
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = cameraUri?.let(Uri::parse)
        cameraUri = null
        if (uri != null) {
            if (taken) attach(listOf(uri), deleteAfter = true) else runCatching { ctx.contentResolver.delete(uri, null, null) }
        }
    }
    fun capture() {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", File(dir, "capture-${System.currentTimeMillis()}.jpg"))
        cameraUri = uri.toString()
        try {
            takePicture.launch(uri)
        } catch (_: ActivityNotFoundException) {
            cameraUri = null
            imageError = ctx.getString(R.string.no_camera_app)
        }
    }

    // A white sheet with a field's edge, lifted off the desk: where the next message is written.
    Surface(
        color = tokens.surface, shape = Corner, shadowElevation = SheetElevation, border = BorderStroke(1.dp, tokens.edge),
        modifier = Modifier.fillMaxWidth().imePadding().padding(horizontal = 12.dp).padding(top = 4.dp, bottom = 10.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (choose) {
                OutlinedTextField(
                    value = optionsText, onValueChange = { optionsText = it },
                    label = { Text(stringResource(R.string.options_one_per_line)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 8.dp), minLines = 2, maxLines = 6,
                )
            }
            if (images.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    images.forEachIndexed { i, src ->
                        Box {
                            ImageThumb(src, ComposerThumb)
                            FilledIconButton(
                                onClick = { images = images.filterIndexed { k, _ -> k != i } },
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(20.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = tokens.surface, contentColor = tokens.text),
                            ) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove_image), Modifier.size(14.dp)) }
                        }
                    }
                }
            }
            // While a model loads, the composer says when it can be used rather than that nothing is loaded.
            if (engine.loading) {
                Text(stringResource(Words.COMPOSER_LOADING), style = MaterialTheme.typography.bodySmall, color = tokens.muted, modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
            }
            if (imageError.isNotEmpty()) {
                Text(imageError, color = tokens.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp).padding(top = 6.dp))
            }
            var more by remember { mutableStateOf(false) }
            // Whether an image can go: the loaded model reads them (GET /api/info, model.vision).
            // The entries stay, disabled, with the reason: the feature is learnt by seeing it.
            val model = engine.info?.model
            val imageWhy = when {
                choose -> ctx.getString(R.string.image_not_with_choice)
                !engine.ready || model == null -> ctx.getString(R.string.no_model_loads_images)
                !model.vision -> ctx.getString(R.string.model_does_not_read_images)
                else -> null
            }
            // The sheet is the field's edge: the field itself draws none. It has the sheet's whole
            // width, with the controls on a line below, as the web and iOS composers lay it out: on a
            // phone, + and Send (or Stop) beside it left the words a third of the screen.
            TextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text(stringResource(if (choose) R.string.question else R.string.message)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 4.dp),
                maxLines = 6,
                shape = Corner,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.more)) }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (choose) R.string.back_to_a_message else R.string.choose_from_options)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_checklist), null) },
                            onClick = { choose = !choose; more = false },
                        )
                        HorizontalDivider(color = tokens.line)
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.image)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_image), null) },
                            enabled = imageWhy == null,
                            onClick = { more = false; pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.take_photo)) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_photo_camera), null) },
                            enabled = imageWhy == null,
                            onClick = { more = false; capture() },
                        )
                        if (imageWhy != null) {
                            Text(
                                imageWhy, style = MaterialTheme.typography.bodySmall, color = tokens.muted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 240.dp),
                            )
                        }
                    }
                }
                // The agent's two choices, on the line the web and iOS composers put them: the folder
                // a conversation works in, and what it may do there. They stay visible whenever the
                // server offers tools, because without a folder there are none at all (docs/agent.md).
                if (chat.caps.tools) {
                    Box {
                        AssistChip(
                            onClick = { wsMenu = true },
                            label = { Text(chat.workspace?.name ?: stringResource(R.string.no_folder), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp)) },
                            trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                        DropdownMenu(expanded = wsMenu, onDismissRequest = { wsMenu = false }) {
                            // Without a folder a conversation is plain chat: it keeps its messages and
                            // loses its tools, and no file is touched.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.no_folder)) },
                                onClick = { wsMenu = false; Chat.setAgent(workspace = "") },
                            )
                            chat.workspaces.forEach { w ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(w.name)
                                            Text(w.path, style = MaterialTheme.typography.bodySmall, color = tokens.muted)
                                        }
                                    },
                                    onClick = { wsMenu = false; Chat.setAgent(workspace = w.id) },
                                )
                            }
                            HorizontalDivider(color = tokens.line)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_folder)) },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                onClick = { wsMenu = false; pathError = ""; addFolder = true },
                            )
                        }
                    }
                    Box {
                        AssistChip(
                            onClick = { modeMenu = true },
                            label = { Text(stringResource(modeName(chat.mode))) },
                            trailingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                        DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                            MODES.forEach { m ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(stringResource(modeName(m)), color = if (m == ConversationSummary.MODE_FULL) tokens.warn else Color.Unspecified)
                                            Text(stringResource(modeWhy(m)), style = MaterialTheme.typography.bodySmall, color = tokens.muted)
                                        }
                                    },
                                    onClick = { modeMenu = false; Chat.setAgent(mode = m) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (chat.running) {
                    FilledTonalButton(onClick = { Chat.stop() }, shape = Corner, contentPadding = PaddingValues(horizontal = 16.dp)) { Text(stringResource(R.string.stop)) }
                } else {
                    val options = if (choose) Decide.parseOptions(optionsText) else emptyList()
                    FilledIconButton(
                        shape = CircleShape,
                        colors = primaryIconButtonColors(),
                        onClick = {
                            // Drop focus so the keyboard retracts: the answer streams into the space it covered.
                            focus.clearFocus()
                            if (choose) {
                                Decisions.choose(prompt, options)
                                prompt = ""
                            } else {
                                val text = prompt
                                val attached = images
                                prompt = ""
                                images = emptyList()
                                imageError = ""
                                // Not taken: what was to go comes back, and the error card says why.
                                // The store answers from its own thread; the screen's state is written on Main.
                                Chat.send(text, attached) { ok ->
                                    if (!ok) scope.launch {
                                        prompt = text
                                        images = attached
                                    }
                                }
                            }
                        },
                        enabled = (prompt.isNotBlank() || (images.isNotEmpty() && !choose)) && engine.serverUp && !chat.sending &&
                            decision?.running != true && (!choose || options.size >= 2),
                    ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(if (choose) R.string.choose else R.string.send)) }
                }
            }
            // A folder is added by its absolute path: the server says what it made of it, and its own
            // words are shown (a relative path, or one that is not a folder, is refused there).
            if (addFolder) {
                val adding = remember { mutableStateOf(false) }
                val couldNotAdd = stringResource(R.string.could_not_add_folder)
                AlertDialog(
                    onDismissRequest = { if (!adding.value) addFolder = false },
                    title = { Text(stringResource(R.string.add_folder_2)) },
                    text = {
                        Column {
                            Text(stringResource(R.string.conversation_given_folder_works), style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = pathText, onValueChange = { pathText = it; pathError = "" },
                                label = { Text(stringResource(R.string.absolute_path)) },
                                placeholder = { Text("/storage/emulated/0/Documents/notes") },
                                singleLine = true,
                                isError = pathError.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            )
                            if (pathError.isNotEmpty()) {
                                Text(pathError, color = tokens.err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = pathText.isNotBlank() && !adding.value,
                            onClick = {
                                adding.value = true
                                Chat.addWorkspace(pathText) { w, why ->
                                    adding.value = false
                                    if (w == null) {
                                        pathError = why ?: couldNotAdd
                                        return@addWorkspace
                                    }
                                    // In use straight away: a folder added is a folder chosen.
                                    Chat.setAgent(workspace = w.id)
                                    // Added outside the app's own storage without all-files access: from
                                    // here the folder lists as empty to the model, so the person is
                                    // asked for the access now, while they are looking at the folder
                                    // they just added, and the engine is restarted on the way back if
                                    // it was granted.
                                    if (outsideAppStorageNeedsAllFiles(ctx, pathText)) {
                                        runCatching {
                                            askAllFiles.launch(
                                                android.content.Intent(
                                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                    Uri.parse("package:${ctx.packageName}"),
                                                )
                                            )
                                        }
                                    }
                                    pathText = ""
                                    pathError = ""
                                    addFolder = false
                                }
                            },
                        ) { Text(stringResource(if (adding.value) R.string.adding else R.string.add)) }
                    },
                    dismissButton = { TextButton(onClick = { addFolder = false }) { Text(stringResource(R.string.cancel)) } },
                )
            }
        }
    }
}

/** The thumbnail of an image waiting to be sent: smaller than in the transcript, it sits above the keyboard. */
private val ComposerThumb = 64.dp

/** The modes a conversation can be set to, in the order the chip offers them (docs/agent.md). */
private val MODES = listOf(
    ConversationSummary.MODE_ASK,
    ConversationSummary.MODE_READ_ONLY,
    ConversationSummary.MODE_FULL,
)

/** What a mode is called: "Ask", "Read only", "Full". */
@StringRes
private fun modeName(mode: String): Int = when (mode) {
    ConversationSummary.MODE_READ_ONLY -> R.string.mode_read_only
    ConversationSummary.MODE_FULL -> R.string.mode_full
    else -> R.string.mode_ask
}

/** What a mode means, said under its name as the web chip says it. */
@StringRes
private fun modeWhy(mode: String): Int = when (mode) {
    ConversationSummary.MODE_READ_ONLY -> R.string.mode_read_only_why
    ConversationSummary.MODE_FULL -> R.string.mode_full_why
    else -> R.string.mode_ask_why
}

/** Up to [limit] bytes of [input]: a file past the largest image allowed is refused without being read whole. */
private fun readUpTo(input: InputStream, limit: Long): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    var left = limit
    while (left > 0) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
        if (n < 0) break
        out.write(buf, 0, n)
        left -= n
    }
    return out.toByteArray()
}

/**
 * Where the answer will be, before its first word: the logo breathing, a few words on the stage,
 * and while the prompt is read a thin bar that fills with the engine's own count ([Prefill]). No
 * figure: what a person needs on a long read is to see it move (the web UI's `Waiting`).
 */
@Composable
private fun WaitingRow(sending: Boolean, prefill: Prefill?) {
    val engine by Engine.state.collectAsStateWithLifecycle()
    val loading = engine.info?.state.let { it == "loading" || it == "planning" }
    val reading = prefill?.reading == true
    var long by remember { mutableStateOf(false) }
    LaunchedEffect(reading) {
        long = false
        if (reading) {
            kotlinx.coroutines.delay(Prefill.LONG_READ_MS)
            long = true
        }
    }
    val share by androidx.compose.animation.core.animateFloatAsState(prefill?.share ?: 0f, label = "read")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatusLogo(ConversationStatus.Mood.BUSY, 28.dp)
        Column(Modifier.widthIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // One order on every UI: a model still loading, the message on its way, the prompt
            // read, then the wait for the first word.
            val words = when {
                loading -> Words.LOADING
                sending -> Words.SENDING
                reading -> if (long) Words.READING_LONG else Words.READING
                else -> Words.THINKING
            }
            Text(stringResource(words), style = MaterialTheme.typography.bodySmall, color = tokens.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (prefill?.worthABar == true) {
                LinearProgressIndicator(
                    progress = { share }, modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = tokens.seal, trackColor = tokens.line, drawStopIndicator = {},
                )
            }
        }
    }
}

/** The bar's title: the conversation's (or "New chat"), and under it the model answering, if one is. */
@Composable
private fun ChatTitle(title: String?, model: String?) {
    Column {
        Text(title?.ifEmpty { null } ?: stringResource(R.string.new_chat), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        if (model != null) {
            Text(model, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = tokens.onShellMuted)
        }
    }
}
