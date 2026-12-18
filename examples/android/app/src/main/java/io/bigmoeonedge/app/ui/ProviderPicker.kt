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

@Composable
internal fun ProviderPicker(route: String, enabled: Boolean) {
    var show by remember { mutableStateOf(false) }
    TextButton(onClick = { show = true }, enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current,
            disabledContentColor = LocalContentColor.current.copy(alpha = 0.6f))) {
        Text(if (route.isBlank() || route == "local") "BigMoE ▾" else route.substringAfter('/').take(22) + " ▾", maxLines = 1)
    }
    if (!show) return
    var base by remember { mutableStateOf("http://127.0.0.1:8094/v1") }
    var model by remember { mutableStateOf("qwen4-nord") }
    var key by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val chatId = remember { Chat.state.value.open?.id }
    fun applyRoute(value: String) {
        if (Chat.state.value.open?.id != chatId || Chat.state.value.running || Chat.state.value.sending) {
            busy = false; note = "Разговор изменился. Откройте выбор заново."; return
        }
        busy = true
        Chat.setAgent(route = value) { ok -> scope.launch {
            busy = false
            if (ok) { Chat.clearError(); show = false } else note = "Не удалось сохранить выбор"
        } }
    }
    AlertDialog(onDismissRequest = { if (!busy) show = false }, title = { Text("Источник модели") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { applyRoute("local") }, enabled = !busy) { Text("Встроенный BigMoE") }
            Text("Nord / OpenAI-совместимый сервер")
            OutlinedTextField(base, { base = it; models = emptyList(); key = ""; note = "" }, enabled = !busy, singleLine = true, label = { Text("Адрес API с /v1") })
            OutlinedTextField(key, { key = it }, enabled = !busy, singleLine = true, label = { Text("Ключ провайдера (Nord: пусто)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(model, { model = it }, enabled = !busy, singleLine = true, label = { Text("Модель") })
            TextButton(enabled = !busy, onClick = {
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
        TextButton(enabled = !busy && model.isNotBlank(), onClick = {
            busy = true
            scope.launch {
                try {
                    val name = model.trim()
                    val id = withContext(Dispatchers.IO) { Engine.api().ensureProvider(checkedBase(base), name, key) }
                    applyRoute("$id/$name")
                } catch (e: Exception) { busy = false; note = e.message ?: "Ошибка сохранения" }
            }
        }) { Text("Подключить") }
    }, dismissButton = { TextButton(enabled = !busy, onClick = { show = false }) { Text("Отмена") } })
}
