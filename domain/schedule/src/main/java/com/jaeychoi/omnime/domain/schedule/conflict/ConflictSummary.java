package com.jaeychoi.omnime.domain.schedule.conflict;

import java.util.List;
import java.util.Optional;

/**
 * 목록 한 줄에 싣는 겹침 — 수와 첫 줄. 수가 0이면 "확인했고 없다"이다(확인하지 않은 줄에는 이것 자체가 없다).
 *
 * @param first 가장 이른 것. 수가 0이면 비어 있다
 */
public record ConflictSummary(int count, Optional<ScheduleConflict> first) {

    static ConflictSummary of(List<ScheduleConflict> found) {
        return new ConflictSummary(found.size(), found.stream().findFirst());
    }
}
