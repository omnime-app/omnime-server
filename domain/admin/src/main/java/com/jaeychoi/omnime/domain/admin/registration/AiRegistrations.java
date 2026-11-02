package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * "AI로 등록" 한 묶음(일정 등록 › AI로 등록).
 *
 * <p>{@code steps}는 다섯 단계이고 배열 순서가 화면 순서다. 단계마다 사람 수({@code users})와 건수({@code events}), 앞 단계
 * 사람 수에 대한 비율({@code rate}, 첫 단계와 앞 단계가 0명이면 {@code null})을 든다.
 *
 * <ol>
 *   <li>{@code visited} — 기간 안에 AI 화면을 연 사람({@code conversation_opened}, 앱 이벤트). 건수는 연 횟수다. 앱 버전·기기 필터와
 *       {@code entry}는 이 단계에 걸리고 뒤 단계는 이 사람들에서 이어진다.
 *   <li>{@code requested} — 그중 {@code counting}대로 그 방문에 이어 <b>사용자가 보낸 요청</b>이 있는 사람. 건수는 그 요청 수다.
 *       사용자가 보낸 요청은 해석 요청 중 메신저에서 흘러들어온 것이 아닌 것이고(글·사진·음성·공유·메모·AI 분석), 다시 보내기는
 *       따로 세지 않는다({@link RequestSourceOutcome}).
 *   <li>{@code found} — 그 요청 가운데 제안을 하나 이상 남긴 요청이 있는 사람. 건수는 그런 요청 수다.
 *   <li>{@code registered} — 그 요청이 남긴 제안이 캘린더에 들어간 사람(눌러서·자동·고쳐서, {@link RegistrationOutcomes}).
 *       건수는 들어간 제안 수다.
 *   <li>{@code returned} — ②의 사람 가운데, ②에서 센 첫 요청 뒤 7일 안에 사용자가 다른 요청을 또 보낸 사람(방문과 무관).
 *       건수는 그 뒤 요청 수다. 기간 끝 가까이 온 사람은 아직 7일이 지나지 않았을 수 있다.
 * </ol>
 *
 * <p>{@code entries}는 들어온 곳별 방문과 요청({@code entry} 필터와 무관하게 전부). {@code sources}와 {@code outcomes}는 방문과
 * 잇지 않고 기간 안의 <b>모든</b> 요청을 센다 — 공유하기처럼 AI 화면을 거치지 않는 요청도 여기 있다. 메신저 요청은
 * {@code sources}에 {@code messenger}로 따로 있고 {@code outcomes}와 퍼널에는 들어가지 않는다. 시험 계정 빼기는 모두에 걸린다.
 */
public record AiRegistrations(
        MetricWindow window,
        EventFilter filter,
        String counting,
        long countingMinutes,
        Optional<String> entry,
        long returnDays,
        List<FunnelStep> steps,
        List<EntryConversion> entries,
        List<RequestSourceOutcome> sources,
        RegistrationOutcomes outcomes) {}
