package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;

/**
 * 일정 바탕 밖의 곁 줄 — 출처({@code schedule_origins})·기념일({@code schedule_anniversaries})·음력({@code schedule_lunar_dates})·캘린더
 * 이음({@code calendar_event_links})을
 * 일정 목록 하나에 한 번씩 묶어 읽고, 일정 행을 쓴 뒤 같은 트랜잭션에서 곁 줄을 쓴다(재설계 PR-E 3-1·3-2·3-4·10절). 저장소 조각이라 부르는 쪽의
 * 트랜잭션에서 돈다.
 *
 * <p>예전에는 일정 행마다 하위 조회 일곱({@code @Formula})이 캘린더 이음을 읽었다 — 서버 원본 넷은 {@code source = 'CALENDAR'}가 막아 대부분 건너뛰었다.
 * 출처 칸이 곁 줄로 가면서 그 가드가 사라지므로 같은 변경에서 묶어 읽기로 바꿨다(목록 하나에 조회 넷).
 *
 * <p><b>출처는 만들 때의 사실이다</b> — 넣을 때만 적고 고치지 않는다(이음을 풀어도·동기화를 꺼도 그대로).
 */
interface ScheduleBaseSides {

    /** 출처 종류. 줄이 없으면 손으로 만든 일정(MANUAL)이다. */
    enum OriginKind {
        /** AI 제안을 받아들여 만든 일정. 해석·메신저 출처를 함께 든다. */
        AI,
        /** 아이폰 캘린더 짝을 싣고 만든 일정(가져온 사본). 고칠 수 있다. */
        CALENDAR_DEVICE,
        /** 서버가 바깥 캘린더(네이버 예약)에서 한 방향으로 가져온 일정. 읽기 전용이다. */
        CALENDAR_SERVER;

        /** 도메인의 출처·읽기 전용에서 — 손으로 만든 일정이면 비어 있다. */
        static OriginKind of(Schedule schedule) {
            return switch (schedule.source()) {
                case MANUAL -> null;
                case AI -> AI;
                case CALENDAR -> schedule.isReadOnly() ? CALENDAR_SERVER : CALENDAR_DEVICE;
            };
        }

        static ScheduleSource sourceOf(OriginKind kind) {
            return kind == null ? ScheduleSource.MANUAL : kind == AI ? ScheduleSource.AI : ScheduleSource.CALENDAR;
        }
    }

    /**
     * 일정 하나의 곁 사실.
     *
     * @param kind 출처 종류(비어 있으면 MANUAL)
     * @param messenger 메신저 출처(AI만)
     * @param milestoneDays 며칠째 회차(없으면 빈 목록)
     * @param devicePair 기기 연결의 이어진 이음(연결이 여럿이면 가장 먼저 만든 것)
     * @param imported 서버 연결의 이어진 이음에서 읽은 가져온 원본(제공자 키·캘린더 주소·캘린더 이름·이벤트 id) — 캘린더 출처만
     * @param lunar 음력으로 고른 일정의 음력 날(양력이면 비어 있다)
     */
    record Base(
            OriginKind kind,
            UUID interpretationId,
            ScheduleOrigin messenger,
            Integer sinceYear,
            List<Integer> milestoneDays,
            ExternalCalendarLink devicePair,
            ScheduleOrigin imported,
            ScheduleLunar lunar) {

        static final Base NONE = new Base(
                null,
                null,
                ScheduleOrigin.none(),
                null,
                List.of(),
                ExternalCalendarLink.none(),
                ScheduleOrigin.none(),
                null);

        /** 도메인 출처 — 캘린더 일정은 가져온 원본, 그 밖은 메신저 출처. */
        ScheduleOrigin origin() {
            return kind == OriginKind.CALENDAR_DEVICE || kind == OriginKind.CALENDAR_SERVER ? imported : messenger;
        }

        Base withPair(ExternalCalendarLink pair) {
            return new Base(kind, interpretationId, messenger, sinceYear, milestoneDays, pair, imported, lunar);
        }

        Base withImported(ScheduleOrigin origin) {
            return new Base(kind, interpretationId, messenger, sinceYear, milestoneDays, devicePair, origin, lunar);
        }

        Base withAnniversary(Integer year, List<Integer> days) {
            return new Base(kind, interpretationId, messenger, year, days, devicePair, imported, lunar);
        }

        Base withLunar(ScheduleLunar date) {
            return new Base(kind, interpretationId, messenger, sinceYear, milestoneDays, devicePair, imported, date);
        }
    }

    /** 일정마다 곁 사실. 곁 줄이 하나도 없는 일정은 빠진다(부르는 쪽이 {@link Base#NONE}으로 읽는다). 조회는 다섯이다. */
    Map<UUID, Base> basesOf(Collection<UUID> scheduleIds);

    /** 새 일정들의 출처 줄을 한 번에 넣는다. 손으로 만든 일정은 줄이 없다. 일정 행을 내보낸 뒤 부른다. */
    void insertOrigins(Collection<Schedule> schedules);

    /**
     * 기념일 줄을 일정의 값에 맞춘다(일정 행을 쓴 뒤, 같은 트랜잭션). 값이 없으면 줄을 지운다.
     *
     * <p><b>성격이 기념일이 아닌 것으로 정해진 일정에는 두지 않는다</b>(설계 7절 ScheduleShape) — 모임 성격이나 종류의 성격이 있고 그것이 기념일이
     * 아니면 줄을 지운다. 종류 없는 개인 일정(성격을 모른다)과 아직 모임 곁 줄이 붙지 않은 갓 만든 모임 일정은 값대로 둔다 — 모임 곁 줄을 붙일 때
     * 모임 성격으로 다시 맞춘다({@code JdbcTeamScheduleRecords.attach}).
     *
     * @return 적힌 처음 해와 회차(지웠으면 비어 있다)
     */
    Anniversary syncAnniversary(UUID scheduleId, Integer sinceYear, List<Integer> milestoneDays);

    /**
     * {@link #syncAnniversary}를 새 일정 여럿에 — 줄을 넣기만 한다(규칙은 같다).
     *
     * @return 성격이 기념일이 아닌 것으로 정해져 값을 두지 않은 일정
     */
    java.util.Set<UUID> insertAnniversaries(Collection<Schedule> schedules);

    /**
     * 음력 줄을 일정의 값에 맞춘다(일정 행을 쓴 뒤, 같은 트랜잭션). 값이 없으면(양력) 줄을 지운다. 기념일과 달리 성격을 가리지 않는다 — 다섯
     * 종류 모두 음력으로 고를 수 있다.
     */
    void syncLunar(UUID scheduleId, ScheduleLunar lunar);

    /** {@link #syncLunar}를 새 일정 여럿에 — 음력 일정의 줄을 넣기만 한다. */
    void insertLunars(Collection<Schedule> schedules);

    /** 적힌 기념일 값. */
    record Anniversary(Integer sinceYear, List<Integer> milestoneDays) {

        static final Anniversary NONE = new Anniversary(null, List.of());
    }
}
