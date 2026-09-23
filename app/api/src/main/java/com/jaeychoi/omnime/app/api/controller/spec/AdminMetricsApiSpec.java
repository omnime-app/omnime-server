package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.feature.FeatureActions;
import com.jaeychoi.omnime.domain.admin.metrics.Funnel;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.usage.ImportOutcomes;
import com.jaeychoi.omnime.domain.admin.usage.Retention;
import com.jaeychoi.omnime.domain.admin.usage.TabActions;
import com.jaeychoi.omnime.domain.admin.usage.TabUsage;
import com.jaeychoi.omnime.domain.admin.usage.Usage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminMetricsApiSpec {

    @Operation(
            summary = "운영 요약",
            description =
                    """
                    "지금 정상인가"에 답하는 한 묶음. 가입·일정 생성은 직전 같은 길이 구간과 함께 돌려준다.
                    밀린 잡(stuckPending, stuckRunning)은 기간과 무관하게 지금 값이다.
                    from/to를 주지 않으면 최근 24시간이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "from이 to보다 뒤이거나 기간이 92일을 넘음")
    OverviewMetrics overview(Instant from, Instant to);

    @Operation(
            summary = "입력 퍼널",
            description =
                    """
                    추가 버튼을 누른 사람이 일정을 넣기까지 어디서 떨어지는지. 단계마다 사람 수와 이벤트 수를
                    함께 돌려준다 — 같은 사람이 스무 번 누른 것과 스무 명이 한 번씩 누른 것은 다른 이야기다.
                    steps의 배열 순서가 곧 화면 순서이고, 좁아지는 길만 단계로 둔다.
                    input_completed 단계는 import_submitted 또는 manual_event_created이고, 이벤트별 수는 parts에 있다.
                    mode=independent(기본)는 단계마다 따로 세고, mode=same_session은 같은 세션에서 앞 단계 뒤에
                    온 사람만 센다(session_id가 없는 이벤트는 빠진다).
                    appVersion은 정확히 그 버전, minAppVersion은 그 이상(자리마다 숫자 비교),
                    deviceClass는 기기 종류(phone·pad)가 그것인 이벤트만(값을 보내기 전 빌드는 빠진다),
                    excludeTestUsers=true는 users.is_test 계정을 뺀다.
                    breakdowns는 서버가 정한 축(갈래 선택·입력 출처·직접 만들기 진입점·제안 종류)으로 쪼갠 것이다.
                    2026-09-05 이전 이벤트는 계측 도입 전이라 불완전하다.
                    from/to를 주지 않으면 최근 24시간이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어났거나 mode·minAppVersion·deviceClass 형식이 틀림")
    Funnel funnel(
            Instant from,
            Instant to,
            String mode,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "온보딩 퍼널",
            description =
                    """
                    온보딩이 사람을 실제 사용까지 데려가는지. 두 갈래로 나눠 돌려준다 — 체험을 건너뛴 사람도
                    온보딩을 끝낼 수 있어서 한 줄에 세우면 뒤 단계가 앞 단계의 일부가 아니게 된다.
                    trial은 onboarding_started → onboarding_trial_shared(공유 시트에서 Omnime을 고름) →
                    onboarding_trial_accepted(체험 제안을 추가함)다.
                    completion은 onboarding_started → onboarding_completed → first_import_after_onboarding이다.
                    마지막 단계는 기간 안에 온보딩을 처음 끝낸 시각부터 followUpDays일 안에 import_submitted를
                    보낸 사람이며, 기간 끝을 넘은 가져오기도 센다. 필터는 완료 이벤트 쪽에만 건다.
                    breakdowns는 장면별 도달(onboarding_scene_viewed.scene)과 건너뛴 묶음(onboarding_skipped.chapter)이다.
                    mode·appVersion·minAppVersion·deviceClass·excludeTestUsers는 입력 퍼널과 같다.
                    from/to를 주지 않으면 최근 24시간이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어났거나 mode·minAppVersion·deviceClass 형식이 틀림")
    OnboardingFunnel onboardingFunnel(
            Instant from,
            Instant to,
            String mode,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "해석 품질",
            description =
                    """
                    입력 출처별 결과 분포, confidence 히스토그램(0.1 간격 열 칸), 검토 사유,
                    처리 시간 p50/p95, 재시도율, 잘림 비율, 모델·프롬프트 버전별 성적.
                    NO_SCHEDULE은 FAILED와 나눠 센다 — 잡담에 일정이 없는 것은 실패가 아니다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    InterpretationQuality interpretationQuality(Instant from, Instant to);

    @Operation(
            summary = "메시지 선별",
            description =
                    """
                    선별 상태 분포와 relevance_score 히스토그램(0.05 간격, 통과·탈락을 같은 칸에서 함께 센다).
                    wastedRate는 선별을 통과했는데 NO_SCHEDULE로 끝난 비율 — 임계값을 옮길 근거다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    ScreeningMetrics screening(Instant from, Instant to);

    @Operation(
            summary = "사용량",
            description =
                    """
                    UTC 날짜별 DAU, 그날로 끝나는 7일 WAU·30일 MAU, WAU/MAU, 참여 사용자.
                    활성은 인증된 API 요청(user_daily_activity)이라 앱 버전과 무관하다. 참여는
                    engagedEvents(import_submitted·manual_event_created·proposal_accepted·event_edited) 이벤트라
                    계측된 빌드만 센다. summary는 기간 안의 활성 사용자와 그중 참여한 사용자다.
                    활성 표 도입 전 날짜는 이벤트 수신일로 채운 과소 집계이고, 2026-09-05 이전은 불완전하다.
                    excludeTestUsers=true는 users.is_test 계정을 뺀다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    Usage activeUsers(Instant from, Instant to, boolean excludeTestUsers);

    @Operation(
            summary = "가입 주 코호트 리텐션",
            description =
                    """
                    [from, to)에 가입한 사용자를 UTC 주(월요일 시작, from은 그 주 월요일로 당긴다)로 묶어
                    D1/D7/D30을 준다. DN은 가입일(UTC) + N일 그 하루에 활성(인증된 API 요청)이었는지다 —
                    N일 안에 한 번이라도 온 것이 아니다. eligible은 그 날(UTC)이 이미 끝난 사람 수이고
                    rate = retained / eligible이다. 아직 그 날이 끝나지 않은 사람은 분모에도 분자에도 없다.
                    2026-09-05 이전 활성은 불완전하다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    Retention retention(Instant from, Instant to, boolean excludeTestUsers);

    @Operation(
            summary = "탭 사용",
            description =
                    """
                    tab_viewed 기준 탭별 조회 수·고유 사용자, 머문 시간(다음 tab_viewed의 prev_seconds를
                    prev_tab에 붙여 평균·중앙값, timedViews가 표본 수), 그리고 app_foregrounded 바로 다음
                    tab_viewed의 탭(firstTabs), tab_viewed를 화면 모양(layout: narrow·wide)으로 쪼갠 것(layouts,
                    layout을 보내기 전 빌드는 빠진다). 이벤트 기반이라 계측된 빌드만 센다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    TabUsage tabUsage(
            Instant from,
            Instant to,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "탭별 행동",
            description =
                    """
                    행동 이벤트마다 고유 사용자·이벤트 수와 서버가 정한 속성 키 분해. tab은 그 행동이 주로
                    일어나는 자리(calendar·inbox·settings)이고, 여러 탭에서 일어나는 것은 common이다.
                    검색(search_used)은 모든 탭 머리줄에 있어 common이고 from_tab으로 어느 탭에서 했는지 쪼갠다.
                    actions의 순서가 화면 순서다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    TabActions tabActions(
            Instant from,
            Instant to,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "기능별 행동",
            description =
                    """
                    기능 묶음(groups)마다 행동 이벤트의 고유 사용자·이벤트 수와 서버가 정한 속성 키 분해.
                    묶음은 schedule_type(일정 성격)·steps(하위 작업)·proposals(제안)·upcoming(예정)·
                    entry(들어오는 길)·settings(설정·연결)·update(업데이트) 순서이고, groups와 actions의 순서가
                    화면 순서다. 세는 방법은 탭별 행동과 같다(퍼널 독립 모드). 속성 값은 저장된 그대로 쪼갠다 —
                    proposal_accepted.kind에는 옛 값 addSteps와 새 값 add_steps가 함께 있을 수 있다.
                    필터는 탭별 행동과 같다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    FeatureActions featureActions(
            Instant from,
            Instant to,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "가져오기 결과",
            description =
                    """
                    bySource는 interpretation_jobs의 입력 출처 × 상태(모든 빌드, 서버 이력). submitted·failed·
                    failures는 앱 이벤트(import_submitted, import_submit_failed의 source × reason)다.
                    submitFailureRate = (실패 이벤트 − 다시 보내기 실패) / 제출 이벤트다 — 앱이 import_submitted를
                    보내기 전에 남기므로 실패한 제출도 제출에 이미 들어 있다. failureRateBySource는 같은 비율을
                    입력 출처(source)별로 준다(submitted·failed·failureRate, 제출이 0이면 0).
                    다시 보내기(source=retry)의 실패는 짝이 되는 제출이 없어 비율에서 빼고 retryFailed에 따로 센다.
                    failed는 다시 보내기까지 포함한 실패 이벤트 전체다. 앱 버전 필터는 이벤트 쪽에만 걸린다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    ImportOutcomes importOutcomes(
            Instant from,
            Instant to,
            String appVersion,
            String minAppVersion,
            String deviceClass,
            boolean excludeTestUsers);
}
