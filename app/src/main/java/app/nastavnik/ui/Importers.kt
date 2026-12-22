package app.nastavnik.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.nastavnik.app

/** Откуда взять страницы: камера, галерея, PDF. Разрешений не нужно — всё через системные окна. */
class Importers(val camera: () -> Unit, val gallery: () -> Unit, val pdf: () -> Unit)

@Composable
fun rememberImporters(onImages: (List<Uri>) -> Unit, onPdf: (Uri) -> Unit): Importers {
    val context = LocalContext.current
    val images by rememberUpdatedState(onImages)
    val pdfs by rememberUpdatedState(onPdf)
    var pendingCamera by rememberSaveable { mutableStateOf<Uri?>(null) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingCamera
        if (ok && u != null) images(listOf(u))
        if (!ok && u != null) runCatching { context.contentResolver.delete(u, null, null) }
        pendingCamera = null
    }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isNotEmpty()) images(uris)
    }
    val doc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { pdfs(it) } }
    return remember(context) {
        fun unavailable(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        Importers(
            camera = {
                runCatching {
                    val f = context.app.notebooks.cameraFile()
                    val u = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
                    pendingCamera = u
                    cam.launch(u)
                }.onFailure {
                    pendingCamera = null
                    unavailable("Не удалось открыть камеру. Выберите фото из галереи.")
                }
            },
            gallery = {
                runCatching { gal.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .onFailure { unavailable("Не удалось открыть галерею.") }
            },
            pdf = {
                runCatching { doc.launch(arrayOf("application/pdf")) }
                    .onFailure { unavailable("Не удалось открыть выбор файлов.") }
            },
        )
    }
}
