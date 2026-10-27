package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 외부 캘린더에서 가져온 일정을 만들고, 원본을 따라 고치고, 원본과 함께 지운다. 사용자가 부르는 경로가
 * 아니라 서버의 동기화만 부른다.
 *
 * <p>사용자 경로({@link UpdateSchedule}·{@link DeleteSchedule})와 나뉘는 이유는 읽기 전용 검사다. 그쪽은
 * 가져온 일정을 거절해야 하고 이쪽은 가져온 일정만 다룬다. 같은 자리에 두면 "누가 부르는가"를
 * 파라미터로 받게 되고, 그 깃발 하나가 잘못 켜지는 날 사용자가 원본을 덮는다.
 */
@RequiredArgsConstructor
public class SyncImportedSchedules {

    private final ScheduleRepository schedules;

    /**
     * 같은 이벤트로 이미 만든 일정이 있으면 새로 만들지 않고 원본대로 맞춰 돌려준다. 대응표를 적기
     * 전에 멈춘 동기화가 남긴 일정을 여기서 다시 붙든다. 동기화가 지운 것(연결을 끊었다 다시 이음, 원본에서 사라졌다 돌아옴)도
     * 되살려 같은 id로 맞춘다.
     */
    public Schedule create(UUID userId, ImportedScheduleContent content, ScheduleOrigin origin) {
        Optional<Schedule> existing = schedules
                .findImported(userId, origin.platform(), origin.externalMessageId())
                .or(() -> schedules.reviveImported(userId, origin.platform(), origin.externalMessageId()));
        if (existing.isPresent()) {
            Optional<Schedule> updated = update(userId, existing.get().id(), content);
            if (updated.isPresent()) {
                return updated.get();
            }
            // 찾은 직후 사라졌다. 지운 쪽이 이겼다고 보지 않는다 — 원본에는 아직 이벤트가 있다.
        }
        return schedules.save(Schedule.imported(userId, content, origin));
    }

    /**
     * 원본이 바뀐 것을 따라간다. 그 사이 일정이 사라졌으면 빈 값이다.
     *
     * <p>가져온 일정이 아니면 그대로 둔다. 대응표가 어긋나 사용자가 만든 일정을 가리키더라도 원본의 내용으로
     * 그것을 덮으면 안 된다.
     */
    public Optional<Schedule> update(UUID userId, UUID id, ImportedScheduleContent content) {
        return schedules.update(
                id, userId, current -> current.isReadOnly() ? current.reimportedWith(content) : current);
    }

    /**
     * 원본에서 사라진 일정을 지운다. 가져온 일정이 아니면 건드리지 않는다 — 대응표가 어긋나 사용자가
     * 만든 일정을 가리키더라도 동기화가 그것을 지우면 안 된다. 이미 없으면 조용히 지나간다.
     */
    public void delete(UUID userId, UUID id) {
        schedules
                .findByIdAndUserId(id, userId)
                .filter(Schedule::isReadOnly)
                .ifPresent(schedule -> schedules.deleteById(schedule.id(), ScheduleDeletion.bySync()));
    }

    /** 그 제공자에서 가져온 일정을 전부 지운다. 가져오기 연결을 끊을 때 쓴다. */
    public int deleteAll(UUID userId, String platform) {
        return schedules.deleteAllImported(userId, platform);
    }
}
