package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;

import com.jaeychoi.omnime.domain.admin.cost.AiCost;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsage;
import com.jaeychoi.omnime.domain.admin.growth.Activation;
import com.jaeychoi.omnime.domain.admin.home.Home;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.registration.AiRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.DeletedSchedules;
import com.jaeychoi.omnime.domain.admin.registration.ManualRegistrations;
import com.jaeychoi.omnime.domain.admin.usage.Retention;
import com.jaeychoi.omnime.domain.admin.usage.Usage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 분석 화면의 공통 쿼리: {@code from}·{@code to}(ISO 시각, 주지 않으면 최근 24시간), {@code appVersion}(정확히 그 버전),
 * {@code deviceClass}(phone·pad), {@code excludeTestUsers}(기본 true). 앱 버전·기기는 앱 이벤트에만 걸린다 — 서버 기록에는 없다.
 * 금액은 원 정수다(달러→원 환율은 서버 설정 {@code ai.budget.krw-per-usd}).
 */
@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminMetricsApiSpec {

    @Operation(
            summary = "홈 › 한눈에",
            description =
                    """
                    "오늘 괜찮은가"에 답하는 한 묶음. signups·activeUsers·requesters·requests·registrations는 직전 같은 길이
                    구간(previous)과 함께 준다. requesters/requests는 사용자가 보낸 요청(메신저 자동·다시 보내기 제외)의 사람 수와
                    요청 수, registrations는 기간 안에 만들어진 AI 제안 가운데 캘린더에 들어간 수(눌러서·자동·고쳐서, 메신저 자동
                    포함)이고 registrationRate는 그 비율이다. aiCost는 monthFrom(주지 않으면 to가 든 UTC 달의 1일)부터 to까지의 AI
                    비용과 Plus 가정 매출·13% 선·비율이다. stuckRunning(10분 넘게 끝나지 않은 잡)·overduePending(5분 넘게 시작하지
                    못한 잡)·openInquiries는 지금 값이다. byHour는 UTC 정시별 [요청, 캘린더 등록], aiFunnel은 AI로 등록의 앞 네
                    단계를 window=session으로 센 것이다. 단계마다 rate(앞 단계 사람 수 대비, 첫 단계·앞 단계 0명이면 null)가 붙는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    Home home(
            Instant from,
            Instant to,
            Instant monthFrom,
            String appVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "일정 등록 › AI로 등록",
            description =
                    """
                    steps는 visited(conversation_opened, 앱 이벤트) → requested → found → registered → returned이고 ②~⑤는 서버 기록이다.
                    단계마다 users(사람 수)·events(건수)·rate(앞 단계 사람 수 대비 이 단계 사람 수, 첫 단계와 앞 단계가 0명이면 null)를
                    준다. requested는 방문에 이어 사용자가 보낸 요청(글·사진·음성·공유·메모·
                    AI 분석, 메신저 자동과 다시 보내기 제외)이 있는 사람이다. window=session(기본)은 AI 화면을 연 뒤 30분 안의 요청,
                    window=7d는 기간 안 첫 방문 뒤 7일 안의 요청을 그 방문의 요청으로 센다. found는 그 요청 가운데 제안을 하나 이상
                    남긴 것(다시 보내기가 남긴 것 포함), registered는 그 제안 가운데 캘린더에 들어간 것(수락·자동 반영·고쳐서 추가),
                    returned는 첫 요청 뒤 7일 안에 다른 요청을 또 보낸 사람이다. entry를 주면 그 들어온 곳의 방문만 센다.
                    entries는 들어온 곳별 [visits, visitors, requesters, requestRate]다. sources는 기간 안의 모든 요청을 보낸 방식
                    (text·image·voice·share·memo·analysis·messenger)별로 결과(found·noSchedule·failed·held·answered·inProgress)와
                    등록률(registered/proposals)로 나눈 것이고 messenger는 사용자 퍼널에 들어가지 않는다. outcomes는 사용자가 보낸
                    요청이 남긴 제안의 등록 결과 [tapped, automatic, edited, rejected, pending]다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간·window·entry·필터가 규칙을 벗어남")
    AiRegistrations aiRegistrations(
            Instant from,
            Instant to,
            String window,
            String entry,
            String appVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "지운 일정",
            description =
                    """
                    기간 안에 지운(지움 표시가 기간 안인) 일정의 묶음 숫자. 일정 줄·제목·사람은 싣지 않는다. 되살린 일정은 세지 않는다.
                    total·omni(Omni가 만든 것, 출처 AI)·omniShare. byVia는 지운 길(deleted_via: APP 앱에서 · PROPOSAL 제안 반영 ·
                    SYNC 캘린더 동기화 · TEAM 모임을 나가며 넘길 사람이 없음 · TEAM_DELETED 모임 삭제 · ROSTER 근무표)별 [via, total, omni].
                    byActor는 OWNER(주인)·OTHER(주인 아닌 사람)·SERVER(사람 없이 서버가), byOrigin은 만든 길
                    MANUAL·AI·CALENDAR_DEVICE·CALENDAR_SERVER. ages는 만든 지 얼마 만에 지웠나
                    (under_1h·1h_1d·1d_7d·7d_30d·over_30d)별 [bucket, total, omni]. medianAgeMinutes·omniMedianAgeMinutes는 가운데 값(분),
                    없으면 비어 있다. 시험 계정은 일정 주인으로 거른다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    DeletedSchedules deletedSchedules(Instant from, Instant to, boolean excludeTestUsers);

    @Operation(
            summary = "일정 등록 › 직접 등록",
            description =
                    """
                    steps는 opened(event_form_opened, 앱 이벤트) → saved(손으로 만든 일정 — 출처 줄 schedule_origins가 없는 일정, 서버 기록)다.
                    서버 기록에는 들어온 곳이 없어 두 단계는 따로 센다. saved의 rate는 연 사람 대비 저장한 사람이라 1을 넘을 수 있다. entries는 들어온 곳(entry)별 [opens, openers, saves, savers,
                    saveRate]이고 저장 쪽은 manual_event_created 이벤트의 entry다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    ManualRegistrations manualRegistrations(
            Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "성장 › 활성화",
            description =
                    """
                    기간 안에 가입한 사람(signedUp)의 코호트. onboardingCompleted는 그중 onboarding_completed를 보낸 사람(시각
                    무관), firstRequest7d는 가입 뒤 7일 안에 사용자가 보낸 요청이 있는 사람, firstRegistration7d는 가입 뒤 7일 안에
                    일정을 캘린더에 등록한 사람(손으로 만든 일정 또는 캘린더에 들어간 AI 제안)이다. matured는 가입 뒤 7일이 이미
                    지난 사람이고 maturedFirstRequest7d·maturedFirstRegistration7d는 그중 첫 요청을 한 사람, 첫 요청과 첫 등록을 모두 한
                    사람이다. 비율(분모가 0이면 null): onboardingCompletedRate = onboardingCompleted / signedUp,
                    firstRequest7dRate = maturedFirstRequest7d / matured, firstRegistration7dRate = maturedFirstRegistration7d /
                    maturedFirstRequest7d. 7일 단계는 7일이 지난 사람만 분모로 삼는다 — 아직 기회가 남은 사람을 넣으면 최근 코호트가
                    늘 낮아 보인다. 앱 버전·기기 필터는 온보딩 이벤트에만 걸린다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    Activation activation(Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "사용량",
            description =
                    """
                    UTC 날짜별 DAU, 그날로 끝나는 7일 WAU·30일 MAU, WAU/MAU, 참여 사용자. 활성은 인증된 API 요청
                    (user_daily_activity)이다. **참여는 그날 일정을 캘린더에 등록한 사람이다**(서버 기록) — 손으로 만든 일정(만든 때)
                    또는 캘린더에 들어간 AI 제안(정해진 때, 메신저 자동 포함). summary는 기간 안의 활성 사용자와 그중 같은 기간에
                    등록한 사용자다.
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
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    Retention retention(Instant from, Instant to, boolean excludeTestUsers);

    @Operation(
            summary = "AI › 비용",
            description =
                    """
                    원천은 사용량 장부(ai_usage_records). totalKrw·userInitiatedKrw(사람이 누른 요청)·automaticKrw(메신저 자동)는
                    원 정수, costPerRequestKrw(합계 ÷ 기간 안 해석 잡 수)·costPerActiveUserKrw(합계 ÷ 활성 사용자)는 소수 한 자리다.
                    usersOverBudget은 기간 안 비용이 제 요금제의 한 달 예산 이상인 사람(기간을 한 달로 줄 때 뜻이 맞는다).
                    assumedRevenueKrw는 Plus 가정 매출(설정 admin.metrics.assumed-monthly-revenue-krw), costLineKrw는 그
                    revenueShareLimit(13%) 선, revenueShare는 합계 ÷ 가정 매출(가정 매출이 0이면 비어 있다). daily는 UTC 날마다의
                    [date, costKrw, cumulativeKrw], byPromptModel은 지시문 판 × 모델별 [prompt, model, calls, costKrw]다.
                    unpricedCalls는 제공자가 비용을 알려 주지 않아 0으로 센 부름 수다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간이 규칙을 벗어남")
    AiCost aiCost(Instant from, Instant to, boolean excludeTestUsers);

    @Operation(
            summary = "해석 품질",
            description =
                    """
                    입력 출처별 결과 분포, confidence 히스토그램(0.1 간격 열 칸), 검토 사유,
                    처리 시간 p50/p95, 재시도율, 잘림 비율, 모델·프롬프트 버전별 성적.
                    NO_SCHEDULE은 FAILED와 나눠 센다 — 잡담에 일정이 없는 것은 실패가 아니다.
                    byKind는 기간 안에 만들어진 제안의 조치(CREATE·UPDATE·CANCEL·ADD_STEPS·EDIT_STEPS·EDIT_COURSE)별
                    [total, registered, rejected, pending, registeredRate, rejectedRate]다 — 고쳐져 바뀐 제안과 다시 보내기가 거둔
                    제안은 뺀다.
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
            summary = "기능 › 기능 사용",
            description =
                    """
                    묶음 memo·share·calendar_sync·course·challenge·recurring_drag·search·widget·tabs 순서로, 항목마다
                    [label, source, count, users]를 준다. course 묶음에는 앱 이벤트 course_stops_added·course_stop_edited·
                    course_stop_deleted·course_map_opened·course_view_changed가 함께 있다. source=event면 label이 앱 이벤트 이름이고 count는 이벤트 수, source=server면
                    서버 기록 항목(memo_requests·share_links_created·share_joins·calendar_accounts_connected·calendar_events_linked·
                    course_stops_saved·course_edits_registered·challenge_checks)이다. groups와 items의 순서가 화면 순서다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    FeatureUsage features(Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);
}
