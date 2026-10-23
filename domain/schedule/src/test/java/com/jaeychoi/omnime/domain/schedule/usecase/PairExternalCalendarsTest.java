package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairRequest;
import com.jaeychoi.omnime.domain.schedule.port.ExternalCalendarPairs.PairWrite;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;

/** 내 개인 일정은 묶어서, 나머지는 한 건 수정으로. 어느 쪽이든 결과는 보낸 순서대로다. */
class PairExternalCalendarsTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final List<UUID> sentAlone = new ArrayList<>();
    private final UpdateSharedSchedule updateSharedSchedule =
            new UpdateSharedSchedule(
                    access,
                    schedules,
                    new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
                    members,
                    Clock.systemUTC()) {
                @Override
                public Schedule update(
                        UUID userId,
                        UUID scheduleId,
                        com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate update,
                        Long seenVersion) {
                    sentAlone.add(scheduleId);
                    return super.update(userId, scheduleId, update, seenVersion);
                }
            };

    @Test
    void sendsOnlyWhatTheBatchDidNotOwnThroughTheSingleUpdate() {
        UUID batched = UUID.randomUUID();
        UUID taken = UUID.randomUUID();
        Schedule theirs = schedules.save(Schedule.create(OTHER, meeting()));
        PairExternalCalendars pairing = new PairExternalCalendars(
                writing(List.of(PairWrite.PAIRED, PairWrite.TAKEN, PairWrite.NOT_OWNED)), updateSharedSchedule);

        List<PairExternalCalendars.Outcome> outcomes = pairing.pairAll(
                OWNER, List.of(request(batched, "EK-1"), request(taken, "EK-2"), request(theirs.id(), "EK-3")));

        assertThat(outcomes.get(0).rejection()).isEmpty();
        assertThat(outcomes.get(1).rejection()).hasValue(PairExternalCalendars.TAKEN);
        assertThat(outcomes.get(2).rejection()).as("남의 일정은 한 건 수정이 거절한다").isPresent();
        assertThat(sentAlone).containsExactly(theirs.id());
        assertThat(outcomes)
                .extracting(PairExternalCalendars.Outcome::scheduleId)
                .containsExactly(batched, taken, theirs.id());
    }

    private static PairRequest request(UUID scheduleId, String eventId) {
        return new PairRequest(scheduleId, new ExternalCalendarLink("apple_local", eventId));
    }

    private static NewSchedule meeting() {
        return new NewSchedule("회의", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static ExternalCalendarPairs writing(List<PairWrite> written) {
        return new ExternalCalendarPairs() {
            @Override
            public List<Pair> page(UUID userId, String provider, Optional<UUID> after, int limit) {
                return List.of();
            }

            @Override
            public Release release(UUID userId, String provider, Collection<UUID> importedScheduleIds) {
                return new Release(0, 0, 0, List.of());
            }

            @Override
            public List<PairWrite> pairOwned(UUID userId, List<PairRequest> pairs) {
                return written;
            }
        };
    }
}
