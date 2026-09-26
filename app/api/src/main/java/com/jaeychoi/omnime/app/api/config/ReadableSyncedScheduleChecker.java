package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.integration.calendar.SyncedScheduleChecker;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * 캘린더 동기화 링크가 가리키는 일정을 그 사람이 볼 수 있는지 확인한다 — 소유한 일정과 함께하는 일정. 함께하는 일정도 아이폰
 * 캘린더로 내보낸다. {@code domain:integration}과 {@code domain:schedule}을 함께 아는 곳은 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>없는 일정과 남의 일정을 구분하지 않고 둘 다 {@link ScheduleNotFoundException}이다 — 404로
 * 존재 여부를 감추는 일정 API의 규칙을 그대로 따른다. 가르면 이 엔드포인트가 임의의 UUID가
 * 실재하는지 물어보는 창구가 된다.
 *
 * <p>한 번에 여러 건을 확인하는 이유는 요청이 묶음이기 때문이다. 링크마다 한 건씩 읽으면 500개짜리
 * 동기화 한 번이 500번의 조회가 된다. 멤버 표는 소유한 것으로 다 채워지지 않을 때만 읽는다.
 */
@RequiredArgsConstructor
final class ReadableSyncedScheduleChecker implements SyncedScheduleChecker {

    private final ScheduleRepository schedules;
    private final ScheduleMembers members;

    @Override
    public void requireReadable(UUID userId, Collection<UUID> scheduleIds) {
        Set<UUID> missing = new LinkedHashSet<>(scheduleIds);
        if (missing.isEmpty()) {
            return;
        }
        schedules.findAllByIdInAndUserId(missing, userId).stream()
                .map(Schedule::id)
                .forEach(missing::remove);
        if (!missing.isEmpty()) {
            Set<UUID> joined = members.joinedBy(userId).stream()
                    .map(ScheduleMember::scheduleId)
                    .collect(Collectors.toSet());
            missing.removeAll(joined);
        }
        missing.stream().findFirst().ifPresent(id -> {
            throw new ScheduleNotFoundException(id);
        });
    }
}
