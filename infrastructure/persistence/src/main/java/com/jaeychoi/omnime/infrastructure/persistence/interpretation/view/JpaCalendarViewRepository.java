package com.jaeychoi.omnime.infrastructure.persistence.interpretation.view;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewAnswer;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 요청마다의 보기 답. 잡 id가 행의 id라 다시 남기면 같은 행을 고친다({@code save}가 있는 id를 합친다) — 답을 남긴 뒤 잡을 끝내지 못해
 * 다시 돈 시도가 부딪히지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaCalendarViewRepository implements CalendarViewRepository {

    private final InterpretationJobViewJpaRepository views;

    @Override
    public void save(UUID jobId, CalendarViewAnswer answer) {
        views.save(InterpretationJobViewEntity.of(jobId, answer));
    }

    @Override
    public boolean answered(UUID jobId) {
        return views.existsById(jobId);
    }

    @Override
    public Map<UUID, CalendarViewAnswer> findByJobIds(Collection<UUID> jobIds) {
        if (jobIds.isEmpty()) {
            return Map.of();
        }
        return views.findAllById(jobIds).stream()
                .collect(Collectors.toMap(InterpretationJobViewEntity::jobId, InterpretationJobViewEntity::toDomain));
    }
}
