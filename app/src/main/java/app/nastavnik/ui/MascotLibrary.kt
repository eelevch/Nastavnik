package app.nastavnik.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.UUID

/** The original directory remains the first profile, even on upgrades. */
internal class MascotLibrary(context: Context) {
    private val prefs = context.getSharedPreferences("mascot_library", Context.MODE_PRIVATE)
    private val root = File(context.filesDir, "custom/mascot")
    private val ids get() = prefs.getStringSet("ids", emptySet()).orEmpty()
    val active get() = prefs.getString("active", null)?.takeIf { it in ids } ?: DEFAULT
    val directory get() = if (active == DEFAULT) root else File(root, active)
    val profiles get() = (listOf(DEFAULT) + ids.sorted()).associateWith {
        prefs.getString(it, null) ?: "Основной"
    }

    fun select(id: String) {
        if (id !in profiles) return
        prefs.edit().putString("active", id).apply()
        CustomMascotSprites.refresh()
    }

    fun save(name: String, create: Boolean) {
        val id = if (create) UUID.randomUUID().toString() else active
        val editor = prefs.edit().putString(id, name.trim())
        if (create) editor.putStringSet("ids", ids + id)
        editor.putString("active", id).apply()
        CustomMascotSprites.refresh()
    }

    fun delete(): Boolean {
        val id = active
        if (id == DEFAULT || !directory.deleteRecursively()) return false
        prefs.edit().remove(id).remove("active").putStringSet("ids", ids - id).apply()
        CustomMascotSprites.refresh()
        return true
    }

    companion object { const val DEFAULT = "base" }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MascotProfiles(onChanged: () -> Unit) {
    val context = LocalContext.current
    val library = remember { MascotLibrary(context) }
    val profiles = remember(CustomMascotSprites.version) { library.profiles }
    val active = library.active
    var edit by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    Text("Мои маскоты", style = MaterialTheme.typography.titleMedium, color = Brand.Ink)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        profiles.forEach { (id, title) ->
            FilterChip(selected = id == active, onClick = { library.select(id); onChanged() },
                label = { Text(title) })
        }
    }
    FlowRow {
        TextButton(onClick = { name = ""; edit = "Новый маскот" }) { Text("+ Создать") }
        TextButton(onClick = { name = profiles.getValue(active); edit = "Имя маскота" }) { Text("Переименовать") }
        if (active != MascotLibrary.DEFAULT) {
            TextButton(onClick = { edit = "Удалить маскота?" }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (failed) Text("Не удалось удалить профиль", color = MaterialTheme.colorScheme.error)
    edit?.let { title ->
        val deleting = title.endsWith("?")
        val create = title == "Новый маскот"
        val duplicate = profiles.any { (id, label) -> (create || id != active) && label.equals(name.trim(), true) }
        AlertDialog(
            onDismissRequest = { edit = null },
            title = { Text(title) },
            text = {
                if (deleting) Text("Все картинки профиля «${profiles[active]}» будут удалены с устройства.")
                else Column {
                    AppTextField(name, { name = it.take(32) }, "Имя маскота")
                    if (duplicate) Text("Это имя уже занято", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = deleting || (name.isNotBlank() && !duplicate), onClick = {
                    failed = if (deleting) !library.delete() else {
                        library.save(name, create)
                        false
                    }
                    edit = null
                    onChanged()
                }) { Text(if (deleting) "Удалить" else "Сохранить") }
            },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Отмена") } },
        )
    }
}
