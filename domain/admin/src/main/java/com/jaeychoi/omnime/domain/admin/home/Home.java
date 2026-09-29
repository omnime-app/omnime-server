package com.jaeychoi.omnime.domain.admin.home;

import java.time.Instant;
import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.CountDelta;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 홈 › 한눈에. "오늘 괜찮은가"에 답하는 한 묶음이다. {@link CountDelta}는 이번 기간과 같은 길이의 직전 기간이다.
 *
 * <ul>
 *   <li>{@code signups} — 가입한 사람({@code users.created_at}).
 *   <li>{@code activeUsers} — 기간이 걸친 UTC 날짜들에 인증된 API 요청을 한 사람({@code user_daily_activity}).
 *   <li>{@code requesters}·{@code requests} — 사용자가 보낸 요청의 사람 수와 요청 수(메신저 자동 제외, 다시 보내기는 따로 세지
 *       않는다 — 일정 등록 › AI로 등록의 요청과 같다).
 *   <li>{@code registrations} — 기간 안에 만들어진 AI 제안 가운데 캘린더에 들어간 것(눌러서·자동·고쳐서, <b>메신저 자동 포함</b>).
 *       {@code registrationRate}는 기간 이번 쪽의 {@code registrations / 그 제안 수}다(고쳐져 바뀐 것·다시 보내기가 거둔 것 제외).
 *   <li>{@code aiCost} — 이번 달 AI 비용과 가정 매출 비율.
 *   <li>{@code stuckRunning} — 시작한 지 10분이 넘도록 끝나지 않은 잡(멈춘 작업). {@code overduePending} — 5분 넘게 시작하지
 *       못한 잡(밀린 작업). {@code openInquiries} — 답하지 않은 문의. 셋 다 기간과 무관한 지금 값이다.
 *   <li>{@code byHour} — 시간대별 요청과 캘린더 등록.
 *   <li>{@code aiFunnel} — "AI로 등록"의 앞 네 단계(visited → requested → found → registered)를 한 번 쓸 때({@code session})
 *       기준으로 센 것. 단계마다 앞 단계 사람 수에 대한 {@code rate}가 붙는다.
 * </ul>
 *
 * <p>시험 계정 빼기는 멈춘·밀린 작업과 문의를 뺀 전부에 걸린다. 앱 버전·기기 필터는 방문(앱 이벤트)에만 걸린다.
 */
public record Home(
        Instant generatedAt,
        MetricWindow window,
        CountDelta signups,
        CountDelta activeUsers,
        CountDelta requesters,
        CountDelta requests,
        CountDelta registrations,
        double registrationRate,
        HomeAiCost aiCost,
        long stuckRunning,
        long overduePending,
        long openInquiries,
        List<HourlyActivity> byHour,
        List<FunnelStep> aiFunnel) {}
