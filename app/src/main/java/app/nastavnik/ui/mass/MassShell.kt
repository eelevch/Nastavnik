package app.nastavnik.ui.mass

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nastavnik.app
import app.nastavnik.program.SchoolSubject
import app.nastavnik.theme.TabBarPosition
import app.nastavnik.ui.CapsuleTabItem
import app.nastavnik.ui.EdgeBezelCapsule
import app.nastavnik.ui.PhoneBottomCapsule
import app.nastavnik.ui.learn.SberStudioConnectDialog
import app.nastavnik.ui.learn.connectAndVerifyGigaChatKey
import kotlinx.coroutines.launch

/**
 * Главная оболочка массовой редакции (единая для телефона и планшета):
 * 4 лаконичные вкладки — «Наставник · Учебники · Тетради · Профиль» поверх глубокого прогрессивного размытия.
 */
@Composable
fun MassShell(
    tab: MassTab,
    onTab: (MassTab) -> Unit,
    resumeTick: Int,
    openNotebook: (Long) -> Unit,
    openSubject: (SchoolSubject) -> Unit,
    openCoach: (SchoolSubject?, String?, Uri?) -> Unit,
    openCoachConversation: (Long) -> Unit,
    openPractice: () -> Unit,
    openPracticeCode: (String) -> Unit = {},
    openLab: () -> Unit,
    openReview: () -> Unit,
    openMap: () -> Unit,
    openCoachHistory: () -> Unit,
    openCleanHistory: () -> Unit,
    openSettings: () -> Unit,
) {
    val context = LocalContext.current
    val host = context.app
    val scope = rememberCoroutineScope()
    val mc = MassColors.current

    val settings by remember { host.settings.flow() }.collectAsStateWithLifecycle(initialValue = host.settings.load())
    val tablet = remember(settings.deviceRole) { host.isTablet() }
    val tabPos = if (tablet) TabBarPosition.forTablet(settings.tabletTabBar) else TabBarPosition.forPhone(settings.phoneTabBar)

    val isLowRam = remember(context) {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val useRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isLowRam && tabPos == TabBarPosition.BOTTOM
    val contentLayer = rememberGraphicsLayer()
    var rootHeightPx by remember { mutableIntStateOf(0) }

    var showSberDialog by rememberSaveable { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var connectedSuccess by remember { mutableStateOf(false) }
    var connectError by remember { mutableStateOf<String?>(null) }

    val openSberConnect = {
        connectError = null
        connectedSuccess = false
        showSberDialog = true
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(mc.bg),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { rootHeightPx = it.height }
                .then(
                    if (useRealBlur) {
                        Modifier.drawWithContent {
                            contentLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(contentLayer)
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            when (tab) {
                MassTab.STUDY -> MentorHomeScreen(
                    resumeTick = resumeTick,
                    onOpenCoach = openCoach,
                    onOpenCoachConversation = openCoachConversation,
                    onOpenCoachHistory = openCoachHistory,
                    onConnectAi = openSberConnect,
                )
                MassTab.SHELF -> StudyHomeScreen(
                    resumeTick = resumeTick,
                    onOpenSubject = openSubject,
                    onOpenPractice = openPractice,
                    onOpenLab = openLab,
                    onOpenMap = openMap,
                    onOpenTaskByCode = openPracticeCode,
                )
                MassTab.NOTEBOOKS -> MassNotebooksScreen(
                    resumeTick = resumeTick,
                    onOpen = openNotebook,
                )
                MassTab.ME -> MeScreen(
                    resumeTick = resumeTick,
                    onConnectAi = openSberConnect,
                    onOpenReview = openReview,
                    onOpenMap = openMap,
                    onOpenCoachHistory = openCoachHistory,
                    onOpenCleanHistory = openCleanHistory,
                    onOpenSettings = openSettings,
                )
            }
        }
        val capsuleItems = MassTab.entries.map { entry ->
            CapsuleTabItem(
                title = entry.label,
                icon = entry.icon,
                isSelected = entry == tab,
                onClick = { onTab(entry) },
            )
        }
        when (tabPos) {
            TabBarPosition.BOTTOM -> MassBottomBar(
                current = tab,
                onSelect = onTab,
                showLabels = settings.bottomTabShowLabels,
                modifier = Modifier.align(Alignment.BottomCenter),
                contentLayer = if (useRealBlur) contentLayer else null,
                rootHeightPx = rootHeightPx,
            )
            TabBarPosition.BOTTOM_CAPSULE -> PhoneBottomCapsule(
                items = capsuleItems,
                showLabels = settings.bottomTabShowLabels,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            TabBarPosition.LEFT, TabBarPosition.RIGHT, TabBarPosition.BOTH -> EdgeBezelCapsule(
                items = capsuleItems,
                enableLeft = tabPos.hasLeftEdge(),
                enableRight = tabPos.hasRightEdge(),
                showLabels = settings.sideCapsuleShowLabels,
                verticalBias = settings.sideCapsuleBias,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
