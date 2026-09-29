package com.jaeychoi.omnime.domain.admin.registration;

import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter.InvalidEventFilterException;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 일정 등록 › AI로 등록. ①만 앱 이벤트이고 ②~⑤는 서버 기록이다(2026-09-29 결정 Q2) — 앱 버전·네트워크·자동 반영에 따라
 * 빠지는 앱 이벤트({@code proposal_accepted})로 등록을 세지 않는다. 숫자마다의 뜻은 {@link AiRegistrations}에 있다.
 */
@RequiredArgsConstructor
public class GetAiRegistrations {

    /** ⑤ 다시 사용을 기다려 주는 날 수. */
    public static final long RETURN_DAYS = 7;

    /** 목록으로 닫지 않는다 — 앱이 새 들어온 곳을 보내기 시작하면 서버 배포 없이 걸러 볼 수 있어야 한다. */
    private static final Pattern ENTRY = Pattern.compile("[a-z][a-z_]{0,31}");

    private final RegistrationMetricsRepository registrations;

    public AiRegistrations of(MetricWindow window, RegistrationCounting counting, String entry, EventFilter filter) {
        Optional<String> chosenEntry = entry(entry);
        return new AiRegistrations(
                window,
                filter,
                counting.key(),
                counting.span().toMinutes(),
                chosenEntry,
                RETURN_DAYS,
                FunnelStep.withRates(registrations.aiFunnel(window, counting, chosenEntry, filter)),
                registrations.entries(window, counting, filter),
                registrations.sources(window, filter.excludeTestUsers()),
                registrations.outcomes(window, filter.excludeTestUsers()));
    }

    private static Optional<String> entry(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = value.strip();
        if (!ENTRY.matcher(normalized).matches()) {
            throw new InvalidEventFilterException("entry must be an entry name such as tab or widget");
        }
        return Optional.of(normalized);
    }
}
