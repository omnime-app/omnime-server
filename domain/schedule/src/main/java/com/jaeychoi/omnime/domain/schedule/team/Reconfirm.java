package com.jaeychoi.omnime.domain.schedule.team;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * 이 사람에게 기다리는 다시 묻기. 앱이 "다시 답해 주세요"를 붙이는 재료다.
 *
 * @param series 계열 전체에 대한 다시 묻기가 기다린다
 * @param occurrenceDates 회차 하나에 대한 다시 묻기가 기다리는 회차들(원래 날짜), 이른 차례
 */
public record Reconfirm(boolean series, List<LocalDate> occurrenceDates) {

    public Reconfirm {
        occurrenceDates = List.copyOf(occurrenceDates);
    }

    /** 기다리는 다시 묻기 줄만 본다. 다른 갈래·상태는 건너뛴다. */
    public static Reconfirm of(Collection<TeamScheduleRequest> requests) {
        List<TeamScheduleRequest> pending = requests.stream()
                .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                .toList();
        return new Reconfirm(
                pending.stream().anyMatch(TeamScheduleRequest::coversSeries),
                pending.stream()
                        .filter(request -> !request.coversSeries())
                        .map(TeamScheduleRequest::occurrenceDate)
                        .distinct()
                        .sorted()
                        .toList());
    }

    /** 기다리는 다시 묻기가 없다. */
    public boolean isEmpty() {
        return !series && occurrenceDates.isEmpty();
    }
}
