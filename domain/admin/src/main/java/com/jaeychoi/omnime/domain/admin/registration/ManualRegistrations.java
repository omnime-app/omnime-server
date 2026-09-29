package com.jaeychoi.omnime.domain.admin.registration;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 직접 등록 한 묶음(일정 등록 › 직접 등록). {@code steps}는 두 단계이고 배열 순서가 화면 순서다. {@code saved}의
 * {@code rate}는 연 사람 대비 저장한 사람이다 — 두 단계는 따로 세고 앱 버전·기기 필터는 열기에만 걸리므로 1을 넘을 수 있다.
 *
 * <ol>
 *   <li>{@code opened} — 기간 안에 만들기 화면을 연 사람과 연 횟수({@code event_form_opened}, 앱 이벤트).
 *   <li>{@code saved} — 기간 안에 손으로 만든 일정({@code schedules.source = MANUAL}, 서버 기록)의 사람 수와 일정 수. AI 제안을
 *       고쳐서 추가한 것은 AI 등록이라 여기 없다.
 * </ol>
 *
 * <p>두 단계는 따로 센다 — 서버의 일정 기록에는 들어온 곳도 앱 세션도 없어 연 것과 저장한 것을 잇지 못한다. 앱 버전·기기 필터는
 * 이벤트 쪽에만 걸리고, 시험 계정 빼기는 둘 다에 걸린다. {@code entries}는 들어온 곳별 열기와 저장(둘 다 앱 이벤트)이다.
 */
public record ManualRegistrations(
        MetricWindow window, EventFilter filter, List<FunnelStep> steps, List<ManualEntry> entries) {}
