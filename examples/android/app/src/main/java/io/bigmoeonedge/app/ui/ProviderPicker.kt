package io.bigmoeonedge.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.bigmoeonedge.app.chat.Chat
import io.bigmoeonedge.app.engine.Engine
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private fun checkedBase(raw: String): String {
    val base = raw.trim().trimEnd('/')
    val u = URL(base)
    require(u.host.isNotBlank() && u.userInfo == null && u.query == null && u.ref == null &&
        (u.protocol == "https" || (u.protocol == "http" && u.host in listOf("127.0.0.1", "localhost")))) {
        "Используйте HTTPS или HTTP на 127.0.0.1"
    }
    return base
}

private fun discoverModels(raw: String, key: String): List<String> {
    val c = URL(checkedBase(raw) + "/models").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 5000
        c.readTimeout = 8000
        c.instanceFollowRedirects = false
        if (key.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $key")
        check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
        val data = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getJSONArray("data")
        return (0 until data.length()).map { data.getJSONObject(it).getString("id") }.filter { it.isNotBlank() }.distinct()
    } finally { c.disconnect() }
}

private data class SavedSource(val id: String, val url: String, val model: String, val secured: Boolean) {
    val route get() = "$id/$model"
}

private fun savedSources(): List<SavedSource> {
    val data = Engine.api().savedProviders()
    val result = mutableListOf<SavedSource>()
    for (i in 0 until data.length()) {
        val p = data.getJSONObject(i)
        val names = p.optJSONArray("models") ?: continue
        for (j in 0 until names.length()) {
            val name = names.optString(j)
            if (name.isNotBlank()) result.add(SavedSource(p.getString("id"), p.getString("base_url"), name, p.optBoolean("has_key")))
        }
    }
    return result.asReversed()
}

@Composable
internal fun ProviderPicker(route: String, enabled: Boolean) {
    var show by remember { mutableStateOf(false) }
    TextButton(onClick = { show = true }, enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current,
            disabledContentColor = LocalContentColor.current.copy(alpha = 0.6f))) {
        Text(if (route.isBlank() || route == "local") "BigMoE ▾" else route.substringAfter('/').take(22) + " ▾", maxLines = 1)
    }
    if (!show) return
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("external_sources", 0)
    var sources by remember { mutableStateOf(emptyList<SavedSource>()) }
    var selected by remember { mutableStateOf<SavedSource?>(null) }
    var base by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val chatId = remember { Chat.state.value.open?.id }
    fun choose(p: SavedSource?) {
        selected = p; base = p?.url.orEmpty(); model = p?.model.orEmpty()
        key = ""; models = emptyList(); note = ""
    }
    LaunchedEffect(Unit) {
        try {
            sources = withContext(Dispatchers.IO) { savedSources() }
            val last = prefs.getString("last_route", null)
            choose(sources.find { it.route == route } ?: sources.find { it.route == last } ?: sources.firstOrNull())
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { note = "Не удалось прочитать профили. Откройте окно ещё раз." }
        finally { busy = false }
    }
    val reuse = selected?.takeIf { it.url == base && it.model == model.trim() && key.isEmpty() }
    fun applyRoute(value: String) {
        if (Chat.state.value.open?.id != chatId || Chat.state.value.running || Chat.state.value.sending) {
            busy = false; note = "Разговор изменился. Откройте выбор заново."; return
        }
        busy = true
        Chat.setAgent(route = value) { ok -> scope.launch {
            busy = false
            if (ok) {
                if (value != "local") prefs.edit().putString("last_route", value).apply()
                Chat.clearError(); show = false
            } else note = "Не удалось сохранить выбор"
        } }
    }
    AlertDialog(onDismissRequest = { if (!busy) show = false }, title = { Text("Источник модели") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { applyRoute("local") }, enabled = !busy) { Text("Встроенный BigMoE") }
            Text("Nord / OpenAI-совместимый сервер")
            if (sources.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(enabled = !busy, onClick = { expanded = true }) { Text("Сохранённые подключения ▾") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        sources.forEach { p ->
                            DropdownMenuItem(text = { Text("${p.model} · ${p.url} (${p.id})") }, onClick = { choose(p); expanded = false })
                        }
                        DropdownMenuItem(text = { Text("Новое подключение") }, onClick = { choose(null); expanded = false })
                    }
                }
            }
            OutlinedTextField(base, { selected = null; base = it; models = emptyList(); key = ""; note = "" }, enabled = !busy, singleLine = true, label = { Text("Адрес API с /v1") })
            OutlinedTextField(key, { key = it }, enabled = !busy, singleLine = true, label = { Text(if (reuse?.secured == true) "Ключ сохранён • менять не нужно" else "Ключ провайдера (если нужен)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(model, { model = it }, enabled = !busy, singleLine = true, label = { Text("Модель") })
            if (reuse?.secured == true) Text("Подключить — с сохранённым ключом. Для нового запроса списка моделей введите ключ.")
            TextButton(enabled = !busy && reuse?.secured != true && base.isNotBlank(), onClick = {
                busy = true; note = "Получаю список…"
                scope.launch {
                    try {
                        models = withContext(Dispatchers.IO) { discoverModels(base, key) }
                        if (models.size == 1) model = models.first()
                        note = "Доступно моделей: ${models.size}"
                    } catch (e: Exception) { note = e.message ?: "Ошибка подключения" } finally { busy = false }
                }
            }) { Text("Проверить и получить модели") }
            if (note.isNotEmpty()) Text(note)
            models.forEach { id -> TextButton(enabled = !busy, onClick = { model = id }) { Text(id) } }
            Text("При отправке сообщения история разговора и контекст агента передаются на $base. Введённый ключ сохранится у провайдера в BigMoE.")
        }
    }, confirmButton = {
        TextButton(enabled = !busy && base.isNotBlank() && model.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                try {
                    val name = model.trim()
                    val id = reuse?.id ?: withContext(Dispatchers.IO) { Engine.api().ensureProvider(checkedBase(base), name, key) }
                    applyRoute("$id/$name")
                } catch (e: Exception) { busy = false; note = e.message ?: "Ошибка сохранения" }
            }
        }) { Text("Подключить") }
    }, dismissButton = { TextButton(enabled = !busy, onClick = { show = false }) { Text("Отмена") } })
}
