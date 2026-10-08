package com.jaeychoi.omnime.app.api.controller.spec;

import java.time.Instant;

import org.springframework.security.oauth2.jwt.Jwt;

import com.jaeychoi.omnime.domain.admin.behavior.AiSendFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.OnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.TeamFunnels;
import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeatureDetail;
import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeatures;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTime;
import com.jaeychoi.omnime.domain.admin.settings.BehaviorSettings;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 사용 행동 화면. 쿼리는 운영 지표와 같다: {@code from}·{@code to}(ISO 시각, 최대 92일, 주지 않으면 최근 24시간),
 * {@code appVersion}(정확히 그 버전), {@code deviceClass}(phone·pad), {@code excludeTestUsers}(기본 true). 앱 버전·기기는 앱 이벤트에만
 * 걸린다. {@code VIEWER} 이상만 부를 수 있다. {@code measuredSince}는 앱 이벤트를 처음 받은 시각(없으면 null)이다 — 기간이 그 앞으로
 * 걸치면 그 앞은 0이다. 하루는 UTC 날짜다.
 */
@Tag(name = "Admin", description = "관리 콘솔 전용. 사용자 앱은 호출하지 않는다")
public interface AdminBehaviorApiSpec {

    @Operation(
            summary = "사용 행동 › 화면 머문 시간",
            description =
                    """
                    한 번 사용은 app_backgrounded 하나(foreground_seconds). summary는 activeUsers(앱 이벤트를 보낸 사람)·
                    avgDailyForegroundSeconds(앞에 있던 초 합 ÷ 사람·하루)·medianSessionSeconds·avgSessionsPerUserDay·
                    avgTabMovesPerSession(app_start를 뺀 tab_viewed ÷ 한 번 사용)이다. tabs는 upcoming·calendar·settings·ai 순서로
                    늘 넷이다. 탭은 tab_viewed의 prev_tab·prev_seconds, ai는 같은 세션의 ai_opened → 다음 ai_closed(30분 넘으면
                    버림)로 잰다. share는 네 자리 totalSeconds 합에 대한 몫이고, AI 화면은 탭을 덮으므로 AI 시간이 아래 탭에도 들어
                    있다. sessionLengthHistogram은 0·10·30·60·180·300·600초 칸 전부, daily는 기간의 모든 날 × 네 자리,
                    transitions의 share는 from에서 나간 이동 가운데 몫이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    ScreenTime screenTime(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "사용 행동 › 기능 선택",
            description =
                    """
                    기능 사용(/features)의 항목 전부와 AI 열기·요청 보내기·직접 등록·제안 받아들이기/거절·음성·일정 종류 만들기·설정 등을
                    한 줄로 늘어놓고 users가 많은 순으로 준다. key는 앱 이벤트 이름(source=event, count는 이벤트 수)이거나 서버 기록
                    항목(source=server)이다. userShare = users / activeUsers(앱 이벤트를 보낸 사람, 0명이면 0). 서버 기록 항목에는
                    앱 버전·기기가 걸리지 않는다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    BehaviorFeatures features(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "사용 행동 › 기능 선택 › 항목 하나",
            description =
                    """
                    합계(users·count), daily(기간의 모든 날, 빈 날은 0), breakdowns(서버가 정한 속성만, 예: ai_opened.entry·
                    import_submitted.source·settings_item_opened.item). 서버 기록 항목은 breakdowns가 비어 있다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    @ApiResponse(responseCode = "404", description = "기능 선택 목록에 없는 key")
    BehaviorFeatureDetail feature(
            Jwt admin,
            String key,
            Instant from,
            Instant to,
            String appVersion,
            String deviceClass,
            boolean excludeTestUsers);

    @Operation(
            summary = "사용 행동 › 설정 선택",
            description =
                    """
                    settingsVisitors는 설정 탭을 봤거나 설정 항목에 들어간 사람, changers는 changed에 든 사람이다. opened는
                    settings_item_opened.item별, changed는 appearance_changed.changed를 쉼표로 나눈 키와 timezone·calendar_sync(연결
                    성공·끊기)다. current.themes는 사람마다 기간 안 마지막 app_foregrounded.theme, automationModes와 notifications는
                    기간과 무관한 지금 값이다(자동화는 화면만 열어도 기본값이 저장된다). inquiries는 기간 안에 들어온 문의의 종류별 수다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    BehaviorSettings settings(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "사용 행동 › 이탈 지점 › 온보딩",
            description =
                    """
                    steps는 started(onboarding_started) → calendar → assistant → types(onboarding_scene_viewed.scene) →
                    completed(onboarding_completed). 단계마다 앞 단계를 모두 거친 사람만 센다(순서는 묻지 않는다 — 시작과 첫 장면이
                    같은 순간에 실린다). FunnelStep은 기존 모양(name, users, events, parts, rate)이다.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    OnboardingFunnel onboardingFunnel(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "사용 행동 › 이탈 지점 › AI 열고 보내기",
            description =
                    """
                    steps는 opened(ai_opened) → sent(같은 세션에서 연 뒤의 import_submitted). abandonedEntries는 ai_closed.sent=false를
                    들어온 곳(entry)별로 센 것이다(많은 순).
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "기간 또는 필터가 규칙을 벗어남")
    @ApiResponse(responseCode = "403", description = "VIEWER 등급이 아니거나 정지된 계정")
    AiSendFunnel aiSendFunnel(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);

    @Operation(
            summary = "분석 › 모임",
            description =
                    """
                    모임 CTA(2026-10-08 기획 4·5절)의 네 질문. create: 함께 탭 열람 → team_create_started → team_created →
                    team_invite_shared(앞 단계를 모두 거친 사람만) → server_first_member_joined(서버 표: 기간 안에 만든 모임에 기간 안에 첫
                    멤버가 들어온 모임장 수). join: team_invite_resolved(result=ok) → team_join_tapped → team_joined 또는
                    team_join_requested → server_approved(서버 표: 기간 안에 가입 신청이 받아들여진 사람 수). inviteResults는 초대를 연
                    결과별, schedulesCreated·scheduleResponses(action별)는 모임 일정, timePolls(created → answered → decided, 단계마다
                    따로 셈)·timePollManaged(action별)는 일정 조율. rate는 앞 단계 사람 수에 대한 비율. 기간·필터는 다른 행동 화면과 같다.
                    VIEWER 이상.
                    """)
    @ApiResponse(responseCode = "200", description = "조회 성공")
    TeamFunnels teamFunnels(
            Jwt admin, Instant from, Instant to, String appVersion, String deviceClass, boolean excludeTestUsers);
}
