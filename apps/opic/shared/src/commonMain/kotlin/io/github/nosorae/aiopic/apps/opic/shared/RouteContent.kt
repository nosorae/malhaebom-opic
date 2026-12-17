package io.github.nosorae.aiopic.apps.opic.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nosorae.aiopic.libs.debug.DebugTools
import io.github.nosorae.aiopic.ui.featureexam.ExamRoute
import io.github.nosorae.aiopic.ui.featureexam.SurveyRoute
import io.github.nosorae.aiopic.ui.featureexpressions.ExpressionDetailRoute
import io.github.nosorae.aiopic.ui.featureexpressions.ExpressionsRoute
import io.github.nosorae.aiopic.ui.featureexpressions.ReviewRoute
import io.github.nosorae.aiopic.ui.featurehistory.HistoryRoute
import io.github.nosorae.aiopic.ui.featurehome.HomeRoute
import io.github.nosorae.aiopic.ui.featurelive.CoachScriptRoute
import io.github.nosorae.aiopic.ui.featurelive.CoachStartRoute
import io.github.nosorae.aiopic.ui.featurelive.LiveCoachRoute
import io.github.nosorae.aiopic.ui.featureonboarding.consent.ConsentRoute
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyEntryRoute
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyEntryViewModel
import io.github.nosorae.aiopic.ui.featureonboarding.key.KeyProvider
import io.github.nosorae.aiopic.ui.featurepractice.PracticeRoute
import io.github.nosorae.aiopic.ui.featurepractice.PracticeTabRoute
import io.github.nosorae.aiopic.ui.featurereport.AnswerReportRoute
import io.github.nosorae.aiopic.ui.featurereport.SessionReportRoute
import io.github.nosorae.aiopic.ui.featuresettings.SettingsRoute
import io.github.nosorae.aiopic.ui.featuresettings.export.FlagExportRoute
import io.github.nosorae.aiopic.ui.featuresettings.info.AppInfoRoute
import io.github.nosorae.aiopic.ui.featurespeaking.SpeakingCardsRoute
import io.github.nosorae.aiopic.ui.featurespeaking.SpeakingRoute
import io.github.nosorae.aiopic.ui.featurespeaking.SpeakingStartRoute
import io.github.nosorae.aiopic.ui.featurespeaking.SpeakingSummaryRoute
import io.github.nosorae.aiopic.ui.featuretalk.MistakesRoute
import io.github.nosorae.aiopic.ui.featuretalk.PartnerRoute
import io.github.nosorae.aiopic.ui.featuretalk.PlaceholderAvatar
import io.github.nosorae.aiopic.ui.featuretalk.TalkRoute
import io.github.nosorae.aiopic.ui.featuretalk.TalkSummaryRoute
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * 경로마다 그릴 화면. 두 플랫폼 앱 틀이 같이 쓴다. [onOpen] 은 지금 탭의 백스택에 화면을 쌓고,
 * [onExit] 은 시험처럼 뒤로가기를 막은 화면이 스스로 나갈 때 탭의 첫 화면까지 돌아간다.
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
    onExit: () -> Unit,
    onBack: () -> Unit,
    onRestart: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    onBlockBack: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val restart: () -> Unit = { scope.launch { onRestart(AppRoute.start(graph.decideStartUseCase())) } }
    // 코치 시작 시트는 연습 탭과 기록 탭 위에 뜨는 창이라 경로로 쌓지 않는다(F10.1).
    var coachOpen by rememberSaveable { mutableStateOf(false) }
    if (coachOpen) {
        CoachStartRoute(
            viewModel = viewModel { graph.coachStartViewModel },
            onStart = { questionId, question, targetGrade ->
                coachOpen = false
                onOpen(AppRoute.Coach(newId(), questionId, question, targetGrade))
            },
            onResume = { sessionId, questionId, question, targetGrade ->
                coachOpen = false
                onOpen(AppRoute.Coach(sessionId, questionId, question, targetGrade))
            },
            onDismiss = { coachOpen = false },
        )
    }
    // 말하기 연습 시작 시트도 연습 탭과 표현 탭 위에 뜨는 창이다(F16.1, F18.1). 열 때마다 새 키로 ViewModel 을 만들어
    // 고른 값을 이번 연습에만 쓰고(F16.2) 그때 이어폰 연결로 소리 환경을 고른다.
    // ponytail: 닫은 시트의 ViewModel 은 탭 화면이 백스택에서 빠질 때까지 남는다. 한 번에 몇백 바이트라 그대로 둔다.
    var speakingSheet by rememberSaveable { mutableStateOf<String?>(null) }
    val earphones = rememberEarphonesCheck()
    speakingSheet?.let { sheet ->
        SpeakingStartRoute(
            viewModel = viewModel(key = sheet) { graph.speakingStartViewModelFactory.create(earphones()) },
            onStart = {
                speakingSheet = null
                onOpen(AppRoute.Speaking)
            },
            onOpenKeySettings = {
                speakingSheet = null
                onOpen(AppRoute.KeyEntry(KeyProvider.Gemini.id))
            },
            onDismiss = { speakingSheet = null },
        )
    }
    val openSpeakingSheet = { speakingSheet = "speaking-start-${newId()}" }
    when (route) {
        // ponytail: 캐릭터 렌더러(ADR 0050)가 아직 없어 빈 자리를 넘긴다. 렌더러 노드가 이 람다만 바꾼다.
        AppRoute.TalkTab -> TalkRoute(
            viewModel = viewModel { graph.talkViewModel },
            avatar = PlaceholderAvatar,
            onOpenKeySettings = { onOpen(AppRoute.KeyEntry(KeyProvider.Gemini.id)) },
            // 정리 화면은 대화 탭 위에 쌓는다. 뒤로가기나 "다 봤어요" 로 대화 탭에 돌아온다(F25.3).
            onFinish = { onOpen(AppRoute.TalkSummary(it)) },
            modifier = modifier,
        )

        is AppRoute.TalkSummary -> TalkSummaryRoute(
            viewModel = viewModel(key = route.toString()) { graph.talkSummaryViewModelFactory.create(route.talkId) },
            onDone = onBack,
            modifier = modifier,
        )

        AppRoute.MistakesTab -> MistakesRoute(viewModel = viewModel { graph.mistakesViewModel }, modifier = modifier)

        AppRoute.Partner -> PartnerRoute(viewModel = viewModel { graph.partnerViewModel }, modifier = modifier)

        AppRoute.ExamTab -> HomeRoute(
            viewModel = viewModel { graph.homeViewModel },
            // 이어 보기는 진행 중인 회차 id 를 넘기고, 시작은 null 이라 새 회차를 연다(F3).
            onExamClick = { onOpen(AppRoute.Exam(it ?: newId())) },
            onSessionClick = { onOpen(AppRoute.ReportDetail(it)) },
            modifier = modifier,
        )

        AppRoute.PracticeTab -> PracticeTabRoute(
            viewModel = viewModel { graph.practiceTabViewModel },
            onStart = { onOpen(AppRoute.Practice(newId())) },
            onOpenCoach = { coachOpen = true },
            modifier = modifier,
            header = {
                SpeakingCardsRoute(
                    viewModel = viewModel { graph.speakingCardsViewModel },
                    onStartSpeaking = openSpeakingSheet,
                    onOpenRunning = { onOpen(AppRoute.Speaking) },
                    onOpenReview = { onOpen(AppRoute.Review) },
                )
            },
        )

        // 연습 중 화면을 닫거나 정리 화면을 다 보면 들어온 곳(표현 탭, 알림)과 상관없이 연습 탭으로 간다.
        // 연습이 계속된다는 안내와 돌아가기가 연습 탭 카드에 있다(F16.4, F17.7). 탭 경로를 열면 앱 틀이 그 탭의 맨 앞으로 옮긴다.
        AppRoute.Speaking -> SpeakingRoute(
            viewModel = viewModel { graph.speakingViewModel },
            onExit = { onOpen(AppRoute.PracticeTab) },
            // 연습이 끝나면 연습 중 화면을 빼고 그 자리에 정리 화면을 연다. 뒤로가기로 끝난 연습에 돌아가지 않는다(F16.18).
            onFinish = {
                onBack()
                onOpen(AppRoute.SpeakingSummary(it))
            },
            modifier = modifier,
        )

        is AppRoute.SpeakingSummary -> SpeakingSummaryRoute(
            viewModel = viewModel(key = route.toString()) { graph.speakingSummaryViewModelFactory.create(route.practiceId) },
            onOpenCard = { onOpen(AppRoute.Expression(it)) },
            onDone = { onOpen(AppRoute.PracticeTab) },
            modifier = modifier,
        )

        AppRoute.ExpressionsTab -> ExpressionsRoute(
            viewModel = viewModel { graph.expressionsViewModel },
            onOpenCard = { onOpen(AppRoute.Expression(it)) },
            onStartReview = { onOpen(AppRoute.Review) },
            modifier = modifier,
            onStartPractice = openSpeakingSheet,
        )

        is AppRoute.Expression -> ExpressionDetailRoute(
            viewModel = viewModel(key = route.toString()) { graph.expressionDetailViewModelFactory.create(route.cardId) },
            onExit = onBack,
            modifier = modifier,
        )

        AppRoute.Review -> ReviewRoute(viewModel = viewModel { graph.reviewViewModel }, onExit = onBack, modifier = modifier)

        AppRoute.History -> HistoryRoute(
            viewModel = viewModel { graph.historyViewModel },
            onOpenSession = { onOpen(AppRoute.ReportDetail(it)) },
            onOpenAnswer = { onOpen(AppRoute.AnswerReport(it)) },
            onOpenCoach = { coachOpen = true },
            // 끝나지 않은 대화는 그 세션을 이어 간다(F11.8).
            onOpenScript = { onOpen(if (it.finished) AppRoute.CoachScript(it.sessionId, it.questionId, it.question) else AppRoute.Coach(it.sessionId, it.questionId, it.question, it.targetGrade)) },
            modifier = modifier,
        )

        AppRoute.Settings -> SettingsRoute(
            viewModel = viewModel { graph.settingsViewModel },
            onOpenKeyEntry = { onOpen(AppRoute.KeyEntry(it.id)) },
            onOpenFreeTierNotice = { onOpen(AppRoute.FreeTierNotice) },
            onOpenFlagExport = { onOpen(AppRoute.FlagExport) },
            onOpenAppInfo = { onOpen(AppRoute.AppInfo) },
            modifier = modifier,
            onOpenSurvey = { onOpen(AppRoute.Survey) },
            // 실제 디버깅 도구는 디버그 빌드에만 실린다. 릴리스의 빈 모듈은 installed 가 늘 false 라 줄이 없다.
            onOpenDeveloperTools = if (DebugTools.installed) DebugTools::open else null,
            onOpenPartner = { onOpen(AppRoute.Partner) },
        )

        AppRoute.Survey -> SurveyRoute(viewModel = viewModel { graph.surveyViewModel }, onDone = onBack, modifier = modifier)

        is AppRoute.ReportDetail -> SessionReportRoute(
            viewModel = viewModel(key = route.toString()) { graph.sessionReportViewModelFactory.create(route.sessionId) },
            onOpenAnswer = { onOpen(AppRoute.AnswerReport(it)) },
            modifier = modifier,
        )

        is AppRoute.AnswerReport -> AnswerReportRoute(
            viewModel = viewModel(key = route.toString()) { graph.answerReportViewModelFactory.create(route.answerId) },
            modifier = modifier,
        )

        // 시험이 끝나면 시험 화면을 백스택에서 빼고 그 회차 리포트를 연다. 뒤로가기로 끝난 시험에 돌아가지 않는다.
        is AppRoute.Exam -> ExamRoute(
            viewModel = viewModel(key = route.toString()) { graph.examViewModelFactory.create(route.sessionId) },
            onExit = onExit,
            onFinish = {
                onExit()
                onOpen(AppRoute.ReportDetail(route.sessionId))
            },
            modifier = modifier,
        )

        is AppRoute.Practice -> PracticeRoute(
            viewModel = viewModel(key = route.toString()) { graph.practiceViewModelFactory.create(route.answerId, route.questionId, route.script) },
            onExit = onBack,
            onFeedback = {
                onBack()
                onOpen(AppRoute.AnswerReport(it))
            },
            modifier = modifier,
        )

        is AppRoute.Coach -> LiveCoachRoute(
            viewModel = viewModel(key = route.toString()) { graph.liveCoachViewModelFactory.create(route.sessionId, route.questionId, route.question, route.targetGrade) },
            onExit = onBack,
            modifier = modifier,
            onOpenKeySettings = { onOpen(AppRoute.KeyEntry(KeyProvider.Gemini.id)) },
            // 세션이 끝나면 대화 화면을 빼고 그 자리에 스크립트를 연다. 뒤로가기로 끝난 대화에 돌아가지 않는다(F14.1).
            onFinish = {
                onBack()
                onOpen(AppRoute.CoachScript(route.sessionId, route.questionId, route.question))
            },
        )

        is AppRoute.CoachScript -> CoachScriptRoute(
            viewModel = viewModel(key = route.toString()) { graph.coachScriptViewModelFactory.create(route.sessionId, route.question) },
            onPractice = { onOpen(AppRoute.Practice(newId(), route.questionId, it)) },
            modifier = modifier,
        )

        is AppRoute.KeyEntry -> {
            val viewModel = viewModel(key = route.toString()) {
                graph.keyEntryViewModelFactory.create(KeyProvider.entries.firstOrNull { it.id == route.provider })
            }
            BlockBackWhileChecking(viewModel, onBlockBack)
            KeyEntryRoute(viewModel = viewModel, onDone = onBack, onOpenFreeTierNotice = { onOpen(AppRoute.FreeTierNotice) }, modifier = modifier)
        }

        AppRoute.FreeTierNotice -> ConsentRoute(viewModel = viewModel { graph.consentViewModel }, onDone = onBack, modifier = modifier)

        AppRoute.FlagExport -> FlagExportRoute(viewModel = viewModel { graph.flagExportViewModel }, modifier = modifier)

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

@OptIn(ExperimentalUuidApi::class)
private fun newId(): String = Uuid.random().toString()
