package app.nastavnik.ui.mass

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.nastavnik.app
import app.nastavnik.program.SchoolSubject
import app.nastavnik.ui.MainActivity
import app.nastavnik.ui.NotebooksScreen
import app.nastavnik.ui.learn.SberStudioConnectDialog
import app.nastavnik.ui.learn.connectAndVerifyGigaChatKey
import kotlinx.coroutines.launch

/**
 * Главная оболочка массовой редакции (единая для телефона и планшета):
 * 3 чистые вкладки — «Учёба · Тетради · Я».
 */
@Composable
fun MassShell(
    tab: MassTab,
    onTab: (MassTab) -> Unit,
    resumeTick: Int,
    go: (String) -> Unit,
    openNotebook: (Long) -> Unit,
    openSubject: (SchoolSubject) -> Unit,
    openCoach: (SchoolSubject?, String?, Uri?) -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    var showSberDialog by rememberSaveable { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var connectedSuccess by remember { mutableStateOf(false) }
    var connectError by remember { mutableStateOf<String?>(null) }

    if (showSberDialog) {
        SberStudioConnectDialog(
            connecting = connecting,
            connectedSuccess = connectedSuccess,
            errorText = connectError,
            onKeyDetected = { key ->
                if (connecting) return@SberStudioConnectDialog
                connecting = true
                connectError = null
                scope.launch {
                    val res = connectAndVerifyGigaChatKey(host, key)
                    connecting = false
                    res.onSuccess {
                        connectedSuccess = true
                    }.onFailure { e ->
                        connectError = e.message ?: "Не удалось подключить GigaChat"
                    }
                }
            },
            onFinishedSuccess = {
                connectedSuccess = false
                showSberDialog = false
            },
            onDismiss = {
                connectedSuccess = false
                showSberDialog = false
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when (tab) {
                MassTab.STUDY -> StudyHomeScreen(
                    resumeTick = resumeTick,
                    onOpenSubject = openSubject,
                    onOpenCoach = openCoach,
                    onOpenReview = { go(MainActivity.SCREEN_REVIEW) },
                    onConnectAi = {
                        connectError = null
                        connectedSuccess = false
                        showSberDialog = true
                    },
                )
                MassTab.NOTEBOOKS -> NotebooksScreen(
                    resumeTick = resumeTick,
                    onBack = { onTab(MassTab.STUDY) },
                    onOpen = openNotebook,
                    readOnly = false,
                    showBack = false,
                )
                MassTab.ME -> MeScreen(
                    resumeTick = resumeTick,
                    go = go,
                    onConnectAi = {
                        connectError = null
                        connectedSuccess = false
                        showSberDialog = true
                    },
                )
            }
        }
        MassBottomBar(current = tab, onSelect = onTab)
    }
}
