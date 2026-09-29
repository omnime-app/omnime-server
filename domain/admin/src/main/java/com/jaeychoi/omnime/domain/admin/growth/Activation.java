package com.jaeychoi.omnime.domain.admin.growth;

import java.util.Optional;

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
 *   <li>{@code matured} — 가입 뒤 {@code followUpDays}일이 이미 지난 사람. {@code maturedFirstRequest7d}·
 *       {@code maturedFirstRegistration7d}는 그 사람들 가운데 앞의 두 단계에 온 사람이다.
 * </ul>
 *
 * <p><b>비율</b>(없으면 {@code null}, 분모가 0이어도 {@code null}):
 *
 * <ul>
 *   <li>{@code onboardingCompletedRate = onboardingCompleted / signedUp} — 앞 단계(가입) 대비.
 *   <li>{@code firstRequest7dRate = maturedFirstRequest7d / matured}.
 *   <li>{@code firstRegistration7dRate = maturedFirstRegistration7d / maturedFirstRequest7d} — 앞 단계(첫 요청) 대비. 분자는
 *       7일이 지난 사람 가운데 <b>첫 요청도 하고</b> 등록한 사람이라 1을 넘지 않는다(요청 없이 손으로만 등록한 사람은 이 비율에
 *       들어가지 않고 {@code firstRegistration7d}에만 있다).
 * </ul>
 *
 * <p>7일 단계의 분모를 {@code matured}로 좁히는 이유는 가입한 지 7일이 안 된 사람이 아직 기회가 남아 있어서다 — 그들을 분모에 넣으면
 * 최근 코호트의 비율이 늘 낮아 보인다. 온보딩 완료는 가입 전후에 바로 일어나 기다릴 것이 없으므로 {@code signedUp} 전체에 대해 잰다.
 * 단계는 좁아지는 길이 아니다(온보딩을 끝내지 않고 요청할 수 있다) — 첫 요청 비율의 분모가 온보딩 완료가 아니라 {@code matured}인 까닭이다.
 */
public record Activation(
        MetricWindow window,
        EventFilter filter,
        long followUpDays,
        long signedUp,
        long matured,
        long onboardingCompleted,
        long firstRequest7d,
        long firstRegistration7d,
        long maturedFirstRequest7d,
        long maturedFirstRegistration7d,
        Optional<Double> onboardingCompletedRate,
        Optional<Double> firstRequest7dRate,
        Optional<Double> firstRegistration7dRate) {

    static Optional<Double> rate(long part, long whole) {
        return whole == 0 ? Optional.empty() : Optional.of((double) part / whole);
    }
}
