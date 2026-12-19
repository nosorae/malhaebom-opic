package io.github.nosorae.aiopic.apps.opic.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nosorae.aiopic.libs.debug.DebugTools
import io.github.nosorae.aiopic.ui.featureonboarding.consent.ConsentRoute
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyEntryRoute
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyEntryViewModel
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyProvider
import io.github.nosorae.aiopic.ui.featuresettings.SettingsRoute
import io.github.nosorae.aiopic.ui.featuresettings.info.AppInfoRoute
import io.github.nosorae.aiopic.ui.featuretalk.MistakesRoute
import io.github.nosorae.aiopic.ui.featuretalk.PartnerRoute
import io.github.nosorae.aiopic.ui.featuretalk.TalkRoute
import kotlinx.coroutines.launch

/**
 * 경로마다 그릴 화면. 두 플랫폼 앱 틀이 같이 쓴다. [onOpen] 은 지금 탭의 백스택에 화면을 쌓고,
 * [onBack] 은 키 저장, 동의처럼 일을 마친 하위 화면이 한 칸 돌아갈 때 쓴다.
 * [onRestart] 는 첫 실행 화면(S1, S2)을 마쳤을 때 백스택 전체를 시작 분기를 다시 한 첫 화면 하나로 바꾼다.
 * [onBlockBack] 은 화면이 처리 중이라 시스템 뒤로가기와 iOS 가장자리 스와이프를 막아야 할 때 true, 풀 때 false 를 받는다.
 *
 * ViewModel 은 경로 값을 키로 만든다. 같은 화면 모듈이라도 인자가 다르면 다른 ViewModel 이다.
 */
@Composable
internal fun RouteContent(
    route: AppRoute,
    graph: AppGraph,
    onOpen: (AppRoute) -> Unit,
    onBack: () -> Unit,
    onRestart: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    onBlockBack: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val restart: () -> Unit = { scope.launch { onRestart(AppRoute.start(graph.decideStartUseCase())) } }
    when (route) {
        AppRoute.TalkTab -> TalkRoute(
            viewModel = viewModel { graph.talkViewModel },
            avatar = { TalkCharacter(graph.runningTalk, it) },
            onOpenKeySettings = { onOpen(AppRoute.KeyEntry(KeyProvider.Gemini.id)) },
            onOpenPartner = { onOpen(AppRoute.Partner) },
            modifier = modifier,
        )

        AppRoute.MistakesTab -> MistakesRoute(viewModel = viewModel { graph.mistakesViewModel }, modifier = modifier)

        AppRoute.Partner -> PartnerRoute(viewModel = viewModel { graph.partnerViewModel }, modifier = modifier)

        AppRoute.Settings -> SettingsRoute(
            viewModel = viewModel { graph.settingsViewModel },
            onOpenKeyEntry = { onOpen(AppRoute.KeyEntry(it.id)) },
            onOpenFreeTierNotice = { onOpen(AppRoute.FreeTierNotice) },
            onOpenAppInfo = { onOpen(AppRoute.AppInfo) },
            modifier = modifier,
            // 실제 디버깅 도구는 디버그 빌드에만 실린다. 릴리스의 빈 모듈은 installed 가 늘 false 라 줄이 없다.
            onOpenDeveloperTools = if (DebugTools.installed) DebugTools::open else null,
            onOpenPartner = { onOpen(AppRoute.Partner) },
        )

        is AppRoute.KeyEntry -> {
            val viewModel = viewModel(key = route.toString()) {
                graph.keyEntryViewModelFactory.create(KeyProvider.entries.firstOrNull { it.id == route.provider })
            }
            BlockBackWhileChecking(viewModel, onBlockBack)
            KeyEntryRoute(viewModel = viewModel, onDone = onBack, onOpenFreeTierNotice = { onOpen(AppRoute.FreeTierNotice) }, modifier = modifier)
        }

        AppRoute.FreeTierNotice -> ConsentRoute(viewModel = viewModel { graph.consentViewModel }, onDone = onBack, modifier = modifier)

        AppRoute.AppInfo -> AppInfoRoute(modifier = modifier)

        // 첫 실행은 제공사를 정하지 않는다(null). 제공사가 하나뿐이면 그 제공사가 골라져 있다. 키를 저장하면 동의 여부를 다시 읽어 동의 화면이나 홈으로 간다.
        AppRoute.StartKeyEntry -> {
            val viewModel = viewModel(key = route.toString()) { graph.keyEntryViewModelFactory.create(null) }
            BlockBackWhileChecking(viewModel, onBlockBack)
            KeyEntryRoute(viewModel = viewModel, onDone = restart, onOpenFreeTierNotice = { onOpen(AppRoute.FreeTierNotice) }, modifier = modifier)
        }

        AppRoute.StartConsent -> ConsentRoute(viewModel = viewModel { graph.consentViewModel }, onDone = restart, modifier = modifier)
    }
}

/** 키를 확인하는 동안 뒤로 나가지 못하게 한다. 나가면 확인하던 화면이 사라져 키가 저장됐는지 사용자가 알 수 없다. */
@Composable
private fun BlockBackWhileChecking(viewModel: KeyEntryViewModel, onBlockBack: (Boolean) -> Unit) {
    val checking = viewModel.uiState.collectAsStateWithLifecycle().value.checking
    val currentOnBlockBack by rememberUpdatedState(onBlockBack)
    LaunchedEffect(checking) { currentOnBlockBack(checking) }
}
