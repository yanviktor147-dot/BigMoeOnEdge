package io.bigmoeonedge.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.bigmoeonedge.app.chat.asText
import io.bigmoeonedge.app.data.AppPrefs
import io.bigmoeonedge.app.engine.ConfigState
import io.bigmoeonedge.app.engine.ContextWarning
import io.bigmoeonedge.app.engine.contextWarning
import io.bigmoeonedge.app.engine.text
import io.bigmoeonedge.app.engine.Engine
import io.bigmoeonedge.app.engine.ParamSpec
import io.bigmoeonedge.app.engine.UpdateInfo
import io.bigmoeonedge.app.engine.LanAddress
import io.bigmoeonedge.app.engine.ListenPort
import io.bigmoeonedge.app.engine.PlanDecision
import io.bigmoeonedge.app.engine.ValueSource
import io.bigmoeonedge.app.engine.differsFromPlan
import io.bigmoeonedge.app.engine.paramValueFromText
import io.bigmoeonedge.app.engine.paramValueText
import io.bigmoeonedge.app.engine.setByYou
import io.bigmoeonedge.app.engine.resettableKeys
import io.bigmoeonedge.app.engine.advancedCards
import io.bigmoeonedge.app.engine.settingsCards
import io.bigmoeonedge.app.engine.valueSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.bigmoeonedge.app.R

/** The open state's keys for the app's own sections: never a group of the table, whose keys are the engine's. */
private const val APP_SECTION = " app"
private const val SHARE_SECTION = " share"
private const val LOOK_SECTION = " appearance"
private const val MINE_SECTION = " mine"
private const val ADVANCED_SECTION = " advanced"
private fun advancedCard(group: String) = " advanced:$group"

/**
 * Settings, rendered from the engine's parameter table (`GET /api/params`) and nothing else: one
 * card per group in the table's order listing the rows the table offers a form (docs/screens.md,
 * "Settings"). The groups, rows, types, bounds and help all come from the
 * engine, so a knob added there appears here with no app change. Values live in the server's
 * layers; a value set here is the person's and a plan never overrides it. [target] is a parameter a
 * link points at (the Plan screen, the context warning): the page lands on that row and calls
 * [onLanded]. The few settings that are this app's own close the page, and with the metrics switch
 * on, [onOpenMetrics] is one tap from here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(modifier: Modifier = Modifier, target: String = "", onLanded: () -> Unit = {}, onOpenMetrics: () -> Unit = {}) {
    val context = LocalContext.current
    val engine by Engine.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    // Open state per card, by group: every card starts folded, so the page opens as a short list of
    // what can be set and a person opens the one they came for.
    var openCards by remember { mutableStateOf(mapOf<String, Boolean>()) }
    var landedOn by remember { mutableStateOf("") }
    // Where the link landed: "Set by you" for a value the person set, else the row's group.
    var landedMine by remember { mutableStateOf(false) }
    // A link from inside this screen (the context line under "Serve on the network") lands the same way.
    var jump by remember { mutableStateOf("") }
    val landing = target.ifEmpty { jump }
    var confirmReset by remember { mutableStateOf(false) }

    fun set(key: String, value: Any?) = scope.launch {
        Engine.setConfig(mapOf(key to value)).onFailure { snackbar.showSnackbar(it.message ?: context.getString(R.string.not_saved)) }
    }
    fun reset(keys: List<String>) = scope.launch {
        Engine.setConfig(emptyMap(), keys).onFailure { snackbar.showSnackbar(it.message ?: context.getString(R.string.not_reset)) }
    }

    val params = engine.params
    val cfg = engine.config
    // A path is set at launch, not over the API: only a read-only group's (chosen on Models) is shown.
    val settable = remember(params) { params?.filter { it.type != "path" || it.groupReadOnly } }

    // A link to one setting lands on it: its card opened ("Set by you" for a value the person set;
    // else its group's card, under Advanced settings for a row the form leaves to the plan); the row
    // itself scrolls into view. Once per link, so editing another field afterwards does not jump back.
    LaunchedEffect(landing, settable, cfg != null) {
        if (landing.isEmpty() || settable == null || cfg == null) return@LaunchedEffect
        val spec = settable.firstOrNull { it.key == landing }
        onLanded()
        jump = ""
        if (spec == null) return@LaunchedEffect
        landedMine = !spec.groupReadOnly && spec.key in cfg.userKeys
        openCards = openCards + when {
            landedMine -> mapOf(MINE_SECTION to true)
            spec.form || spec.groupReadOnly -> mapOf(spec.group to true)
            else -> mapOf(ADVANCED_SECTION to true, advancedCard(spec.group) to true)
        }
        landedOn = spec.key
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }, navigationIcon = { Box(Modifier.padding(start = 16.dp)) { BrandMark(wordmark = false) } }, colors = shellTopBarColors()) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // First, because it is the one setting that reaches past this phone; its header says the state
            // with the card folded.
            val ctx = contextWarning(engine.info?.model.takeIf { engine.serverUp && engine.info?.ready == true }, params)
            ShareSection(openCards[SHARE_SECTION] == true, { openCards = openCards + (SHARE_SECTION to it) }, engine.port, ctx) { jump = it }
            val lookOpen = openCards[LOOK_SECTION] == true
            FoldCard(stringResource(R.string.appearance), "", lookOpen, onToggle = { openCards = openCards + (LOOK_SECTION to !lookOpen) }) {
                Appearance()
            }
            if (cfg != null && engine.ready && (cfg.reloadRequired || cfg.reloadKeys.isNotEmpty())) {
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.some_changes_only_take), fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(
                            shape = Corner, enabled = cfg.valid,
                            onClick = { scope.launch { Engine.load(null).onFailure { snackbar.showSnackbar(it.message ?: context.getString(R.string.reload_failed)) } } },
                        ) { Text(stringResource(R.string.reload)) }
                    }
                }
            }
            if (cfg != null && !cfg.valid) {
                Text(stringResource(R.string.config_does_not_validate, cfg.error.orEmpty()), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            }

            // While the engine restarts (a sharing change, a new key) the rows stay where they are, so the
            // page keeps its length and its scroll; a line above says why a change waits.
            if (!engine.serverUp) {
                Text(
                    stringResource(if (params != null) R.string.engine_restarting_changes_wait else R.string.engine_not_running),
                    color = if (params != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                )
            }
            when {
                settable == null || cfg == null -> if (engine.serverUp) Text(stringResource(R.string.waiting_engine), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    val decisions = remember(cfg.plan) { cfg.plan.orEmpty().associateBy { it.knob } }
                    val mine = remember(settable, cfg) { setByYou(settable, cfg) }
                    val cards = remember(settable, mine) { settingsCards(settable, mine = mine.map { it.key }.toSet()) }
                    // Everything else a client may set, behind one fold and cut into the same groups: the plan
                    // sets these, and a person who wants to choose (the devices that run the prompt and the
                    // answer, the cache, the reads) finds them all here.
                    val advanced = remember(settable, mine) { advancedCards(settable, mine.map { it.key }.toSet()) }
                    val resettable = remember(settable, cfg) { resettableKeys(cfg.userKeys, cfg.launchKeys, settable) }

                    if (resettable.isNotEmpty()) {
                        TextButton(shape = Corner, onClick = { confirmReset = true }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(stringResource(R.string.fmt_reset_all_values, resettable.size), fontSize = 13.sp)
                        }
                    }
                    if (confirmReset) {
                        AlertDialog(
                            onDismissRequest = { confirmReset = false },
                            title = { Text(stringResource(R.string.reset_all_values)) },
                            text = {
                                Text(
                                    pluralStringResource(R.plurals.reset_values_body, resettable.size, resettable.size),
                                    fontSize = 13.sp,
                                )
                            },
                            confirmButton = { TextButton(shape = Corner, onClick = { confirmReset = false; reset(resettable) }) { Text(stringResource(R.string.reset)) } },
                            dismissButton = { TextButton(shape = Corner, onClick = { confirmReset = false }) { Text(stringResource(R.string.keep)) } },
                        )
                    }

                    // Every value the person set, on the form or off it, in one card and only there: nothing
                    // they set is out of sight, each has its way back, and a reset returns it to its group.
                    if (mine.isNotEmpty()) {
                        val open = openCards[MINE_SECTION] == true
                        FoldCard(stringResource(R.string.fmt_set_by_you, mine.size), "", open, onToggle = { openCards = openCards + (MINE_SECTION to !open) }) {
                            mine.forEach { spec ->
                                ParamRow(
                                    spec, cfg, decisions[spec.key], readOnly = false, landing = landedMine && spec.key == landedOn,
                                    onSet = { set(spec.key, it) }, onReset = { reset(listOf(spec.key)) },
                                )
                            }
                        }
                    }
                    cards.forEach { c ->
                        val open = openCards[c.group] == true
                        FoldCard(c.label, c.help, open, onToggle = { openCards = openCards + (c.group to !open) }) {
                            c.params.forEach { spec ->
                                ParamRow(
                                    spec, cfg, decisions[spec.key], readOnly = c.readOnly, landing = !landedMine && spec.key == landedOn,
                                    onSet = { set(spec.key, it) }, onReset = { reset(listOf(spec.key)) },
                                )
                            }
                        }
                    }
                    if (advanced.isNotEmpty()) {
                        val advOpen = openCards[ADVANCED_SECTION] == true
                        FoldCard(
                            stringResource(R.string.fmt_advanced_settings, advanced.sumOf { it.params.size }),
                            stringResource(R.string.advanced_settings_help),
                            advOpen, onToggle = { openCards = openCards + (ADVANCED_SECTION to !advOpen) },
                        ) {
                            advanced.forEach { c ->
                                val key = advancedCard(c.group)
                                val open = openCards[key] == true
                                FoldCard(c.label, c.help, open, onToggle = { openCards = openCards + (key to !open) }) {
                                    c.params.forEach { spec ->
                                        ParamRow(
                                            spec, cfg, decisions[spec.key], readOnly = false, landing = !landedMine && spec.key == landedOn,
                                            onSet = { set(spec.key, it) }, onReset = { reset(listOf(spec.key)) }, showLevel = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = tokens.line)
            val appOpen = openCards[APP_SECTION] == true
            FoldCard(stringResource(R.string.app), stringResource(R.string.app_card_help), appOpen, onToggle = { openCards = openCards + (APP_SECTION to !appOpen) }) {
                AppSettings(engine.serverUp)
            }
            // Always here, on every front-end: a switch elsewhere hid it, and the person could not find it (#465).
            BmoeCard(Modifier.clickable(onClick = onOpenMetrics), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metrics), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    Text(">", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Hint(stringResource(R.string.metrics_card_help))
            }
            if (io.bigmoeonedge.app.BuildConfig.RELEASE_UPDATES) Updates(engine.serverUp)
            engine.info?.let { Text(stringResource(R.string.fmt_engine_version, it.version), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** A box that folds: its title, a [status] beside it and its help line always, its content once opened. */
@Composable
private fun FoldCard(
    title: String,
    help: String,
    open: Boolean,
    onToggle: () -> Unit,
    status: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BmoeCard(padding = 12.dp) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onToggle)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                status?.let { Spacer(Modifier.width(8.dp)); it() }
                Spacer(Modifier.width(8.dp))
                Text(if (open) "v" else ">", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (help.isNotEmpty()) Hint(help)
        }
        if (open) content()
    }
}

/**
 * Serve on the network: the switch, and once on, what a client on another device needs (the
 * address with the port the server took, the key, the context a client asks for), the port the
 * person prefers, and what sharing costs (the traffic is in clear). The header says the state with
 * the card folded, so whether the phone is reachable is never hidden.
 */
@Composable
private fun ShareSection(open: Boolean, onOpen: (Boolean) -> Unit, port: Int?, ctx: ContextWarning?, onRaise: (String) -> Unit) {
    val context = LocalContext.current
    val words = remember(context) { context.asText() }
    val clipboard = LocalClipboardManager.current
    var share by remember { mutableStateOf(AppPrefs.shareOnNetwork(context)) }
    var key by remember { mutableStateOf(AppPrefs.apiKey(context)) }
    var showKey by remember { mutableStateOf(false) }
    // The phone's own address on this network, followed as the network changes (only while shared):
    // what a client types, not a placeholder to work out.
    var lan by remember { mutableStateOf(emptyList<String>()) }
    if (share) {
        DisposableEffect(Unit) {
            lan = LanAddress.current(context)
            onDispose(LanAddress.watch(context) { lan = it })
        }
    }
    val first = lan.firstOrNull()
    FoldCard(
        stringResource(R.string.serve_on_the_network), "", open, onToggle = { onOpen(!open) },
        status = {
            val (text, colour) = when {
                !share -> stringResource(R.string.off) to MaterialTheme.colorScheme.onSurfaceVariant
                first == null -> stringResource(R.string.serve_on_no_network) to warnColor()
                port == null -> stringResource(R.string.serve_on_starting) to MaterialTheme.colorScheme.onSurfaceVariant
                else -> stringResource(R.string.fmt_serve_on_at, LanAddress.address(first, port)) to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(text, fontSize = 12.sp, color = colour, maxLines = 1)
        },
    ) {
        SwitchRow(
            stringResource(R.string.serve_on_the_network),
            stringResource(R.string.serve_help),
            share,
        ) { on ->
            share = on
            AppPrefs.setShareOnNetwork(context, on)
            Engine.restart(context)
        }
        if (!share) return@FoldCard
        Text(stringResource(R.string.address), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lan.isEmpty()) {
            Text(
                stringResource(R.string.no_network_engine_unreachable),
                fontSize = 12.sp, color = warnColor(),
            )
        }
        if (port == null && lan.isNotEmpty()) Hint(stringResource(R.string.engine_starting_address_appears))
        if (port != null) lan.forEach { ip ->
            val address = LanAddress.address(ip, port)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(address, fontFamily = CodeFont, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(shape = Corner, onClick = { clipboard.setText(AnnotatedString(address)) }) { Text(stringResource(R.string.copy)) }
            }
        }
        Text(stringResource(R.string.api_key), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Masked: the screen may be seen or recorded, and the key is what lets a device in. On its
        // own full-width line, wrapping if it must: a key cut short is copied by hand short and
        // answered 401. Shown in blocks of four to read it off; the text is not selectable, and Copy
        // copies the raw key.
        Text(
            (if (showKey) key else "•".repeat(key.length)).chunked(4).joinToString(" "),
            fontFamily = CodeFont, fontSize = 15.sp, modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(shape = Corner, onClick = { showKey = !showKey }) { Text(if (showKey) stringResource(R.string.hide) else stringResource(R.string.show)) }
            TextButton(shape = Corner, onClick = { clipboard.setText(AnnotatedString(key)) }) { Text(stringResource(R.string.copy)) }
            TextButton(shape = Corner, onClick = { key = AppPrefs.regenerateApiKey(context); Engine.restart(context) }) { Text(stringResource(R.string.new_key)) }
        }
        if (first != null && port != null) Hint(stringResource(R.string.fmt_client_base_url, LanAddress.url(first, port)))
        PortField(port)
        // Where the clients are switched on, what they need: said here whether or not the status
        // line's warning was dismissed.
        if (ctx?.short == true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ctx.text(words), fontSize = 12.sp, color = warnColor(), modifier = Modifier.weight(1f))
                TextButton(shape = Corner, onClick = { onRaise(ctx.key) }) { Text(stringResource(R.string.fmt_raise, ctx.label)) }
            }
        }
        Text(stringResource(R.string.prompts_answers_cross_network), fontSize = 12.sp, color = warnColor())
    }
}

/**
 * The port the person prefers for the server, empty for the server's own default. Applied by
 * restarting the engine; the server moves past a port another program holds, and the field then says
 * where it went, so a client set up for the chosen port is pointed at the one in use.
 */
@Composable
private fun PortField(listening: Int?) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(AppPrefs.port(context)) }
    var text by remember { mutableStateOf(if (chosen > 0) chosen.toString() else "") }
    var error by remember { mutableStateOf<String?>(null) }
    fun commit() {
        val p = ListenPort.chosen(text)
        if (p == null) {
            error = context.getString(R.string.fmt_port_out_of_range, ListenPort.MIN, ListenPort.MAX)
            return
        }
        error = null
        if (p == chosen) return
        chosen = p
        AppPrefs.setPort(context, p)
        Engine.restart(context)
    }
    val hint = error ?: when {
        listening == null -> null
        chosen > 0 && listening != chosen -> stringResource(R.string.fmt_port_in_use, chosen, listening)
        else -> stringResource(R.string.fmt_engine_listens_port, listening)
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; error = null },
        label = { Text(stringResource(R.string.port)) },
        placeholder = { Text(stringResource(R.string.use_default)) },
        isError = error != null,
        supportingText = hint?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) commit() },
    )
}

/**
 * Updates, as on every front-end: nothing checks in the background, the button asks the server to
 * read the signed release feed. A newer release opens its page, where the APK is installed over
 * this one (the release key is the same every time, so models and settings stay).
 */
@Composable
private fun Updates(serverUp: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    BmoeCard(padding = 12.dp) {
        Text(stringResource(R.string.updates), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
        val i = info
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                if (i == null) {
                    Hint(stringResource(R.string.nothing_checks_background_check))
                } else {
                    Text(stringResource(R.string.fmt_this_is_version, i.current), fontSize = 13.sp)
                    Text(if (i.available) stringResource(R.string.fmt_version_available, i.latest) else stringResource(R.string.it_is_the_latest), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                shape = Corner,
                enabled = serverUp && !checking,
                onClick = {
                    checking = true
                    error = ""
                    scope.launch {
                        Engine.checkUpdate().onSuccess { info = it }.onFailure { error = it.message ?: context.getString(R.string.no_answer) }
                        checking = false
                    }
                },
            ) { Text(if (checking) stringResource(R.string.checking) else stringResource(R.string.check_updates)) }
        }
        val page = i?.releasePage
        if (i != null && i.available && page != null) {
            Button(shape = Corner, colors = primaryButtonColors(), modifier = Modifier.fillMaxWidth(), onClick = {
                runCatching {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(page)))
                }
            }) { Text(stringResource(R.string.fmt_get_version, i.latest)) }
            Hint(stringResource(R.string.download_apk_from_release))
        }
        if (error.isNotEmpty()) Text(stringResource(R.string.update_check_failed, error), fontSize = 12.sp, color = warnColor())
        if (!serverUp) Hint(stringResource(R.string.engine_checks_updates_start))
    }
}

/** How the app looks: the theme, applied at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Appearance() {
    val context = LocalContext.current
    val theme by AppPrefs.theme(context).collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.theme), fontSize = 15.sp)
        Hint(stringResource(R.string.follow_system_or_always))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AppPrefs.THEMES.forEachIndexed { i, (value, label) ->
                SegmentedButton(
                    selected = theme == value,
                    onClick = { AppPrefs.setTheme(context, value) },
                    shape = SegmentedButtonDefaults.itemShape(i, AppPrefs.THEMES.size),
                ) { Text(label) }
            }
        }
    }
}

/** The engine process: the settings that are this app's own besides sharing and appearance. */
@Composable
private fun AppSettings(serverUp: Boolean) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(shape = Corner, onClick = { Engine.stop(context) }, enabled = serverUp, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.stop_engine)) }
        OutlinedButton(shape = Corner, onClick = { Engine.start(context) }, enabled = !serverUp, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.start_engine)) }
    }
}

/**
 * One parameter: its label, the control its type asks for, one chip for where its value came from,
 * and the way back (to the plan's value or the default). A row a link [landing] on scrolls into view,
 * is outlined, and its field takes the focus.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ParamRow(
    spec: ParamSpec,
    cfg: ConfigState,
    decision: PlanDecision?,
    readOnly: Boolean,
    landing: Boolean,
    onSet: (Any?) -> Unit,
    onReset: () -> Unit,
    // Say when the row is experimental or a debug aid (Advanced settings, where those rows live).
    showLevel: Boolean = false,
) {
    val value = cfg.value(spec.key)
    val mine = spec.key in cfg.userKeys
    val source = valueSource(mine, decision)
    val planOffer = mine && differsFromPlan(value, decision)
    val bring = remember { BringIntoViewRequester() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(landing) {
        if (!landing) return@LaunchedEffect
        delay(100) // the card and fold this row sits in were opened in the same frame: let them lay out
        bring.bringIntoView()
        if (!readOnly && spec.type != "bool" && spec.type != "choice") runCatching { focus.requestFocus() }
    }
    var mod = Modifier.fillMaxWidth().bringIntoViewRequester(bring)
    if (landing) mod = mod.border(1.dp, tokens.accent, Corner).padding(6.dp)
    Column(mod, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when {
            readOnly -> {
                Text(spec.label, fontSize = 15.sp)
                Text(paramValueText(value).substringAfterLast('/').ifEmpty { stringResource(R.string.none) }, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            spec.type == "bool" -> SwitchRow(spec.label, null, value == true) { onSet(it) }
            spec.type == "choice" -> {
                val idx = spec.choices.indexOfFirst { it.first == value?.toString() }.coerceAtLeast(0)
                LabeledDropdown(spec.label, spec.choices.map { it.second }, idx) { i -> onSet(spec.choices[i].first) }
            }
            else -> NumberOrTextField(spec, value, focus, onSet)
        }
        val (lead, rest) = spec.helpParts()
        var more by remember(spec.key) { mutableStateOf(false) }
        if (lead.isNotEmpty()) Hint(lead)
        val extra = listOfNotNull(
            rest.ifEmpty { null },
            spec.details.ifEmpty { null },
            spec.special.takeIf { it.isNotEmpty() }?.joinToString("; ") { "${it.first} = ${it.second}" },
        )
        if (extra.isNotEmpty()) {
            if (more) extra.forEach { Hint(it) }
            Text(
                if (more) stringResource(R.string.less) else stringResource(R.string.more),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { more = !more }.padding(vertical = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!readOnly) Chip(
                when (source) {
                    ValueSource.YOU -> stringResource(R.string.src_set_by_you)
                    ValueSource.PLAN -> stringResource(R.string.src_from_plan)
                    ValueSource.DEFAULT -> stringResource(R.string.source_default)
                },
                if (source == ValueSource.DEFAULT) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            )
            if (showLevel && spec.level == "experimental") Chip(stringResource(R.string.level_experimental), warnColor())
            if (showLevel && spec.level == "debug") Chip(stringResource(R.string.level_debug), warnColor())
            if (spec.lossy) Chip(stringResource(R.string.changes_reply), warnColor())
            if (spec.scope == "request") Chip(stringResource(R.string.per_message), MaterialTheme.colorScheme.onSurfaceVariant)
            if (spec.key in cfg.reloadKeys) Chip(stringResource(R.string.needs_reload), warnColor())
            Spacer(Modifier.weight(1f))
            if (!readOnly && mine) {
                val label = when {
                    planOffer -> decision?.valueText?.ifEmpty { decision.value }?.let { stringResource(R.string.fmt_use_plan_value, it) } ?: stringResource(R.string.use_plan_value)
                    source == ValueSource.YOU && decision != null && decision.group.ifEmpty { "set" } == "set" -> stringResource(R.string.let_the_plan_set_it)
                    else -> stringResource(R.string.reset)
                }
                TextButton(shape = Corner, onClick = onReset, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label, fontSize = 12.sp) }
            }
        }
    }
}

/**
 * A number (or `auto`, where the row accepts it) or free text. Saved by the check beside the field,
 * shown while the typed text differs from the saved value, by Done, or when the field is left. Not
 * on a pause: a pause saved a value still being typed ("0" on the way to "0.5"), and the field,
 * rebuilt from the saved value, took the text from under the person's fingers.
 */
@Composable
private fun NumberOrTextField(spec: ParamSpec, value: Any?, focus: FocusRequester, onSet: (Any?) -> Unit) {
    val context = LocalContext.current
    var text by remember(spec.key, value) { mutableStateOf(paramValueText(value)) }
    var error by remember(spec.key) { mutableStateOf<String?>(null) }
    fun commit() {
        if (text == paramValueText(value)) return
        val v = paramValueFromText(spec, text)
        if (v == null) {
            error = context.getString(if (spec.acceptsAuto) R.string.fmt_not_a_type_auto else R.string.fmt_not_a_type, spec.type)
            return
        }
        val n = (v as? Number)?.toDouble()
        if (n != null && ((spec.min != null && n < spec.min) || (spec.max != null && n > spec.max))) {
            // The limits appear only here, when a value is refused; the field otherwise shows what is usual.
            error = if (spec.max != null) context.getString(R.string.fmt_between_values, paramValueText(spec.min), paramValueText(spec.max))
            else context.getString(R.string.fmt_at_least_value, paramValueText(spec.min))
            return
        }
        error = null
        onSet(v)
    }
    // Below the field: the problem, else what the value means (= off) and what is usual.
    val words = remember(context) { context.asText() }
    val hint = error ?: listOfNotNull(spec.specialLabel(value)?.let { stringResource(R.string.fmt_equals_value, it) }, spec.typicalText(words)).joinToString(" · ").ifEmpty { null }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; error = null },
        label = { Text(spec.label) },
        suffix = spec.unit?.let { { Text(it, fontSize = 12.sp) } },
        isError = error != null,
        supportingText = hint?.let { { Text(it) } },
        // Compose keeps the focus when the person taps beside the field or leaves the screen, so
        // Done and the focus alone could lose a typed value: the check saves it in one tap.
        trailingIcon = if (text != paramValueText(value)) {
            { IconButton(onClick = { commit() }) { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.save)) } }
        } else null,
        singleLine = spec.type != "text",
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (!it.isFocused) commit() },
    )
}
