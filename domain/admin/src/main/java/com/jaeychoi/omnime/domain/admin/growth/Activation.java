package com.jaeychoi.omnime.domain.admin.growth;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 성장 › 활성화. <b>기간 안에 가입한 사람</b>(코호트)이 어디까지 왔나. 모든 숫자는 이 코호트의 사람 수다.
 *
 * <ul>
 *   <li>{@code signedUp} — 기간 안에 가입한 사람({@code users.created_at}).
 *   <li>{@code onboardingCompleted} — 그중 온보딩을 끝낸 사람({@code onboarding_completed}, 앱 이벤트, 시각 무관). 앱 버전·기기
 *       필터는 이 이벤트에만 걸린다.
 *   <li>{@code firstRequest7d} — 그중 가입 뒤 {@code followUpDays}일 안에 요청을 보낸 사람(사용자가 보낸 요청, 서버 기록).
 *   <li>{@code firstRegistration7d} — 그중 가입 뒤 {@code followUpDays}일 안에 일정을 캘린더에 등록한 사람(서버 기록). 등록은
 *       손으로 만든 일정({@code source = MANUAL}) 또는 캘린더에 들어간 AI 제안(눌러서·자동·고쳐서, 메신저 자동 포함, 정해진 시각
 *       기준)이다.
 *   <li>{@code matured} — 가입 뒤 {@code followUpDays}일이 이미 지난 사람. 이보다 늦게 가입한 사람은 아직 기회가 남아 있어 뒤 두
 *       비율이 낮게 보일 수 있다.
 * </ul>
 *
 * <p>단계는 좁아지는 길이 아니다 — 온보딩을 끝내지 않고 요청할 수 있다. 각 숫자를 {@code signedUp}에 대해 읽는다.
 */
public record Activation(
        MetricWindow window,
        EventFilter filter,
        long followUpDays,
        long signedUp,
        long matured,
        long onboardingCompleted,
        long firstRequest7d,
        long firstRegistration7d) {}
