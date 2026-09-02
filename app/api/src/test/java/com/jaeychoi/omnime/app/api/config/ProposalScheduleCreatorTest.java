package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleAcceptChoices;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.user.account.GetUserProfile;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 수락된 제안이 확정 일정이 될 때 무엇이 넘어가는지. 반복은 여기서 끊기기 쉬웠다 — 제안 테이블에
 * 자리가 없던 동안 이 매핑이 {@code NONE}을 상수로 넣고 있었다.
 */
class ProposalScheduleCreatorTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00+09:00");

    private final List<Schedule> saved = new ArrayList<>();
    private final ProposalScheduleCreator creator = new ProposalScheduleCreator(
            new CreateSchedule(new CapturingSchedules()), new GetUserProfile(new OneUser()), noOrigin());

    /** 이 테스트가 보는 것은 초안이 일정으로 옮겨지는 매핑이다. 출처 조회는 그 매핑에 관여하지 않는다. */
    private static ProposalOriginLookup noOrigin() {
        return new ProposalOriginLookup(null, null, null, null) {
            @Override
            ScheduleOrigin of(ScheduleProposal proposal) {
                return ScheduleOrigin.none();
            }
        };
    }

    @Test
    void carriesTheRecurrenceIntoTheConfirmedSchedule() {
        creator.createFrom(proposal(DraftRecurrence.WEEKLY, START_AT.plusMonths(3)), ScheduleAcceptChoices.none());

        assertThat(saved).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.WEEKLY);
            assertThat(schedule.recurrenceEndAt()).isEqualTo(START_AT.plusMonths(3));
        });
    }

    /** 끝나지 않는 계열이다. 종료 시각을 지어내지 않는다. */
    @Test
    void leavesAnOpenEndedSeriesOpen() {
        creator.createFrom(proposal(DraftRecurrence.MONTHLY, null), ScheduleAcceptChoices.none());

        assertThat(saved).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.MONTHLY);
            assertThat(schedule.recurrenceEndAt()).isNull();
        });
    }

    @Test
    void aNonRecurringDraftStaysNonRecurring() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(saved).singleElement().satisfies(schedule -> {
            assertThat(schedule.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
            assertThat(schedule.recurrenceEndAt()).isNull();
            assertThat(schedule.timezone()).as("AI는 시간대를 모르므로 사용자 프로필의 것을 쓴다").isEqualTo(ZoneId.of("Asia/Seoul"));
        });
    }

    /** 미리 알림은 초안에 없는 값이라 수락 화면에서 고른 것만 확정 일정에 실린다. */
    @Test
    void carriesTheChosenRemindersIntoTheConfirmedSchedule() {
        creator.createFrom(
                proposal(DraftRecurrence.NONE, null), new ScheduleAcceptChoices(null, List.of(0, 30, 1440), null));

        assertThat(saved)
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of(0, 30, 1440));
    }

    /** 고르지 않으면 알림 없는 일정이다. 서버가 기본값을 끼워 넣지 않는다. */
    @Test
    void aScheduleAcceptedWithoutRemindersHasNone() {
        creator.createFrom(proposal(DraftRecurrence.NONE, null), ScheduleAcceptChoices.none());

        assertThat(saved)
                .singleElement()
                .extracting(Schedule::reminderMinutesBeforeList)
                .isEqualTo(List.of());
    }

    private static ScheduleProposal proposal(DraftRecurrence recurrence, OffsetDateTime recurrenceEndAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                recurrence,
                recurrenceEndAt);
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.92,
                        false,
                        "매주 화요일 회의",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }

    /** 저장된 일정만 붙잡는다. 나머지 조회는 이 매핑과 무관하다. */
    private final class CapturingSchedules implements ScheduleRepository {

        @Override
        public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
            return List.of();
        }

        @Override
        public Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds) {
            return Map.of();
        }

        @Override
        public Schedule save(Schedule schedule) {
            saved.add(schedule);
            return schedule;
        }

        @Override
        public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
            throw new UnsupportedOperationException();
        }

        @Override
        public java.util.List<com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView> findTargetCandidates(
                UUID userId, com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery query) {
            return java.util.List.of();
        }

        @Override
        public CursorPage<Schedule> search(
                UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CursorPage<Schedule> searchAfterCursor(
                UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteById(UUID id) {
            throw new UnsupportedOperationException();
        }
    }

    /** 시간대만 있으면 되는 사용자 하나. */
    private static final class OneUser implements UserRepository {

        @Override
        public Optional<User> findById(UUID userId) {
            return Optional.of(new User(userId, Nickname.of("오늘의나"), ZoneId.of("Asia/Seoul")));
        }

        @Override
        public Optional<SocialIdentity> findIdentityByUserId(UUID userId) {
            return Optional.empty();
        }

        @Override
        public Optional<User> findBySocial(SocialProvider provider, String subject) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsOtherUserWithNickname(Nickname nickname, UUID userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public User register(User user, SocialIdentity identity) {
            throw new UnsupportedOperationException();
        }

        @Override
        public User save(User user) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void softDeleteById(UUID userId, Instant deletedAt) {
            throw new UnsupportedOperationException();
        }
    }
}
