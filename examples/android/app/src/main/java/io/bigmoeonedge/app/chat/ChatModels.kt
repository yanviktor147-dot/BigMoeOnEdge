package io.bigmoeonedge.app.chat

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * A conversation's shapes as the server sends them (docs/agent.md). The app starts its server with
 * `--chat-only`, so a conversation here is plain chat: the person's messages, the model's answers
 * and the server's notices. Decoded tolerantly: a field the server leaves out reads as its empty
 * value, so a server a little older or newer than the app still draws a screen instead of failing
 * a parse, and a kind this app does not draw is skipped.
 */

/** One entry of a conversation, upserted by [id]. */
data class ChatItem(
    val id: String,
    val kind: String,
    val text: String = "",
    val reasoning: String = "",
    val streaming: Boolean = false,
    /** A notice's weight: info, warn or error. */
    val level: String = "",
    /** The images a user item carries, as the data URLs they were sent as. */
    val images: List<String> = emptyList(),
    // ── a tool call (kind == "tool"): docs/agent.md ──

    /** The tool's name, as the server knows it: read_file, write_file, grep_search, ... */
    val tool: String = "",
    /** What the call is doing, in the server's words: the command, the path, the query. */
    val title: String = "",
    /** The call's arguments, as the model wrote them: `{}` until they finished streaming. */
    val args: JSONObject? = null,
    /** composing, running, waiting, done, denied or error; "" for other kinds. */
    val state: String = "",
    /** What the call answered, once it ran: the file's text, the command's output, the error. */
    val result: String = "",
    /** The id the model used for this call, for a run that made several. */
    val callId: String = "",
    /** The MCP server this call goes to, when it is an MCP tool. */
    val mcp: String = "",
    /** A change a write or an edit would make, shown before the person approves it. */
    val diff: String = "",
    /** The file a write or an edit is about, shown before the person approves it. */
    val file: String = "",
    /** How many bytes of arguments have arrived while the call is still being composed. */
    val bytes: Int = 0,
    val providerRate: Double = 0.0,
) {
    companion object {
        const val KIND_USER = "user"
        const val KIND_ASSISTANT = "assistant"
        const val KIND_NOTICE = "notice"
        const val KIND_TOOL = "tool"

        // The states a tool call moves through (docs/agent.md).
        const val TOOL_COMPOSING = "composing"
        const val TOOL_RUNNING = "running"
        const val TOOL_WAITING = "waiting"
        const val TOOL_DONE = "done"
        const val TOOL_DENIED = "denied"
        const val TOOL_ERROR = "error"

        fun of(o: JSONObject): ChatItem = ChatItem(
            id = o.optString("id"),
            kind = o.optString("kind"),
            providerRate = o.optDouble("provider_rate", 0.0),
            text = o.str("text"),
            reasoning = o.str("reasoning"),
            streaming = o.optBoolean("streaming", false),
            level = o.str("level"),
            images = strings(o.optJSONArray("images")),
            tool = o.str("tool"),
            title = o.str("title"),
            args = o.optJSONObject("args"),
            state = o.str("state"),
            result = o.str("result"),
            callId = o.str("call_id"),
            mcp = o.str("mcp"),
            diff = o.str("diff"),
            file = o.str("file"),
            bytes = o.optInt("bytes", 0),
        )

        fun strings(a: JSONArray?): List<String> =
            a?.let { arr -> (0 until arr.length()).mapNotNull { i -> arr.optString(i, "").takeIf { it.isNotEmpty() } } }.orEmpty()

        fun list(a: JSONArray?): List<ChatItem> =
            a?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::of) } }.orEmpty()
    }
}

/** A row of the conversation list. [state]: idle, running or error. */
data class ConversationSummary(
    val id: String,
    val title: String,
    val state: String = STATE_IDLE,
    /** Milliseconds since the epoch; 0 when the server sent none. */
    val updated: Long = 0,
    /** The person's own system prompt; "" for none. */
    val system: String = "",
    /** What the agent may do here: ask, read_only or full (docs/agent.md). */
    val mode: String = MODE_ASK,
    /** The workspace's id, or "" for none: a conversation without one has no tools. */
    val workspace: String = "",
    /** Where the model is sent: "local" or "provider/model"; "" when the server did not say. */
    val route: String = "",
) {
    val busy get() = state == STATE_RUNNING

    /** Tools are offered only when the conversation has both a folder to work in and a mode that may act. */
    val toolsOn get() = workspace.isNotEmpty() && mode != MODE_ASK

    companion object {
        const val STATE_IDLE = "idle"
        const val STATE_RUNNING = "running"
        const val STATE_ERROR = "error"

        const val MODE_ASK = "ask"
        const val MODE_READ_ONLY = "read_only"
        const val MODE_FULL = "full"

        fun of(o: JSONObject): ConversationSummary = ConversationSummary(
            id = o.optString("id"),
            title = o.str("title"),
            state = o.str("state").ifEmpty { STATE_IDLE },
            updated = timeMs(o.opt("updated")),
            system = o.str("system"),
            mode = o.str("mode").ifEmpty { MODE_ASK },
            workspace = o.str("workspace"),
            route = o.str("route"),
        )

        fun list(a: JSONArray?): List<ConversationSummary> =
            a?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::of) } }.orEmpty()
    }
}

/** A folder a conversation may work in: `GET /api/workspaces` answers these. */
data class Workspace(
    val id: String,
    val name: String,
    /** The absolute path on the server's side: what the model is told it may read and write. */
    val path: String,
) {
    companion object {
        fun of(o: JSONObject): Workspace = Workspace(o.optString("id"), o.str("name"), o.str("path"))

        fun list(a: JSONArray?): List<Workspace> =
            a?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::of) } }.orEmpty()
    }
}

/**
 * What this server offers a conversation: `GET /api/agent`. [tools] is whether a conversation may
 * run tools at all, [commands] whether it may also run shell commands, [agents] the named agents the
 * server knows, [mcp] the MCP servers it found.
 */
data class AgentCaps(
    val tools: Boolean = false,
    val commands: Boolean = false,
    val agents: List<String> = emptyList(),
    val mcp: List<String> = emptyList(),
) {
    companion object {
        fun of(o: JSONObject): AgentCaps = AgentCaps(
            tools = o.optBoolean("tools", false),
            commands = o.optBoolean("commands", false),
            agents = ChatItem.strings(o.optJSONArray("agents")),
            mcp = ChatItem.strings(o.optJSONArray("mcp")),
        )
    }
}

/** A conversation with its items: `GET /api/conversations/<id>`. */
data class ConversationFull(val summary: ConversationSummary, val items: List<ChatItem>) {
    companion object {
        fun of(o: JSONObject) = ConversationFull(ConversationSummary.of(o), ChatItem.list(o.optJSONArray("items")))
    }
}

/** A string field, with JSON null and absence both read as "". */
internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

/**
 * A time the server sent, as milliseconds since the epoch: epoch seconds, epoch milliseconds or an
 * ISO 8601 string are all taken, since the contract names the fields and not their encoding.
 */
fun timeMs(v: Any?): Long = when (v) {
    null, JSONObject.NULL -> 0L
    is Number -> v.toLong().let { if (it in 1..99_999_999_999L) it * 1000 else it }
    is String -> v.trim().let { s ->
        s.toLongOrNull()?.let { timeMs(it) }
            ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
            ?: 0L
    }
    else -> 0L
}
