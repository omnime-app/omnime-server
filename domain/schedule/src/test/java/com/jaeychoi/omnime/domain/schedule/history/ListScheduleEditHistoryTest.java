package com.jaeychoi.omnime.domain.schedule.history;

import static com.jaeychoi.omnime.domain.schedule.history.ScheduleEditSnapshotTest.meeting;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 수정 기록을 누가 읽는지(기획 2026-10-09): 일정에 함께하는 사람 — 소유자·멤버(자리와 상관없이), 모임 일정은 만든 사람·참여자. 참여 요청에 답하지
 * 않은 사람·신청한 사람·보기만 하는 모임장은 403, 모르는 사람은 404다.
 */
class ListScheduleEditHistoryTest {

    private static final Instant T0 = Instant.parse("2026-10-09T03:00:00Z");
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID CREATOR = UUID.randomUUID();
    private static final UUID PARTICIPANT = UUID.randomUUID();
    private static final UUID INVITED = UUID.randomUUID();
    private static final UUID APPLICANT = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
    private final ListScheduleEditHistory list =
            new ListScheduleEditHistory(new ResolveScheduleAccess(members, records, teams), members, history);

    private final Schedule shared = schedules.save(Schedule.create(CREATOR, meeting()));
    private final Schedule review = schedules.save(Schedule.create(CREATOR, meeting()));

    {
        history.append(ScheduleEditEntry.created(shared.id(), CREATOR, T0));
        history.append(ScheduleEditEntry.created(review.id(), CREATOR, T0));
    }

    @Test
    void letsTheOwnerAndEveryMemberOfASharedScheduleReadIt() {
        UUID viewer = UUID.randomUUID();
        UUID checker = UUID.randomUUID();
        members.join(shared.id(), viewer, ScheduleRole.VIEWER);
        members.join(shared.id(), checker, ScheduleRole.CHECKER);

        assertThat(list.list(CREATOR, shared.id(), null, 20).content()).hasSize(1);
        assertThat(list.list(viewer, shared.id(), null, 20).content()).hasSize(1);
        assertThat(list.list(checker, shared.id(), null, 20).content()).hasSize(1);
        assertThatThrownBy(() -> list.list(UUID.randomUUID(), shared.id(), null, 20))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void letsOnlyTheCreatorAndParticipantsOfATeamScheduleReadIt() {
        UUID team = teams.team("디자인팀", LEADER);
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, PARTICIPANT, TeamMemberRole.MEMBER);
        teams.join(team, INVITED, TeamMemberRole.MEMBER);
        teams.join(team, APPLICANT, TeamMemberRole.MEMBER);
        records.attach(review.id(), CREATOR, team, TeamAudience.SELECTED, true);
        members.join(review.id(), PARTICIPANT, ScheduleRole.EDITOR);
        records.save(TeamScheduleRequest.pending(review.id(), INVITED, TeamRequestKind.INVITE, null, T0));
        records.save(TeamScheduleRequest.pending(review.id(), APPLICANT, TeamRequestKind.APPLY, null, T0));

        assertThat(list.list(CREATOR, review.id(), null, 20).content()).hasSize(1);
        assertThat(list.list(PARTICIPANT, review.id(), null, 20).content()).hasSize(1);
        for (UUID visitor : List.of(INVITED, APPLICANT, LEADER)) {
            assertThatThrownBy(() -> list.list(visitor, review.id(), null, 20))
                    .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                            .isEqualTo(SchedulePermissionDeniedException.Reason.PARTICIPANT_ONLY));
        }
        assertThatThrownBy(() -> list.list(UUID.randomUUID(), review.id(), null, 20))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    /**
     * "참여자도 수정할 수 있어요"가 꺼진 모임 일정의 참여자는 체크만 하는 자리(CHECKER)지만 참여자다 — 기록을 읽는다. 만든 사람이 끄고 켠 것도 한
     * 줄씩 남고, 같은 값으로 다시 보내면 남지 않는다.
     */
    @Test
    void letsACheckOnlyParticipantReadTheHistoryAndRecordsTheToggle() {
        UUID team = teams.team("디자인팀", LEADER);
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, PARTICIPANT, TeamMemberRole.MEMBER);
        records.attach(review.id(), CREATOR, team, TeamAudience.ALL, true, TeamCategoryType.PLAIN, false);
        members.join(review.id(), PARTICIPANT, ScheduleRole.EDITOR);
        ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
        RecordScheduleEdit edits = new RecordScheduleEdit(
                history,
                schedules,
                new InMemoryScheduleSteps(),
                new InMemoryCourseStops(),
                members,
                records,
                Clock.fixed(T0.plusSeconds(60), ZoneOffset.UTC));
        ChangeParticipantsCanEdit toggle = new ChangeParticipantsCanEdit(access, records, edits);

        assertThat(access.of(PARTICIPANT, review.id()).role()).isEqualTo(ScheduleRole.CHECKER);
        assertThat(list.list(PARTICIPANT, review.id(), null, 20).content()).hasSize(1);

        toggle.change(CREATOR, review.id(), true);
        toggle.change(CREATOR, review.id(), true);

        List<ScheduleEditEntry> entries =
                list.list(PARTICIPANT, review.id(), null, 20).content();
        assertThat(entries)
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.EDITED, ScheduleEditKind.CREATED);
        ScheduleEditChange change = entries.get(0).changes().get(0);
        assertThat(entries.get(0).editorId()).isEqualTo(CREATOR);
        assertThat(change.field()).isEqualTo(ScheduleEditField.PARTICIPANTS_CAN_EDIT);
        assertThat(change.before().participantsCanEdit()).isFalse();
        assertThat(change.after().participantsCanEdit()).isTrue();
    }

    /** 가린 칸만 바꾼 줄은 줄째로 빠지고, 페이지는 보이는 줄로 채운다. */
    @Test
    void skipsEntriesThatOnlyChangedHiddenFieldsAndStillFillsThePage() {
        UUID member = UUID.randomUUID();
        members.join(shared.id(), member, ScheduleRole.VIEWER, null, HiddenFields.of(List.of(HiddenField.MEMO)));
        for (int minute = 1; minute <= 3; minute++) {
            history.append(edited(shared.id(), minute, ScheduleEditField.TITLE));
            history.append(edited(shared.id(), minute * 10, ScheduleEditField.NOTES));
        }

        CursorPage<ScheduleEditEntry> first = list.list(member, shared.id(), null, 2);
        CursorPage<ScheduleEditEntry> second = list.list(member, shared.id(), first.nextCursor(), 2);

        assertThat(first.content())
                .extracting(entry -> entry.changes().get(0).field())
                .containsExactly(ScheduleEditField.TITLE, ScheduleEditField.TITLE);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content())
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.EDITED, ScheduleEditKind.CREATED);
        assertThat(second.hasNext()).isFalse();
        assertThat(list.list(CREATOR, shared.id(), null, 20).content()).hasSize(7);
    }

    /** 기록이 생기기 전의 일정은 마지막 수정을 한 줄로 지어 낸다. */
    @Test
    void offersTheLastEditOfAScheduleMadeBeforeTheHistoryExisted() {
        Schedule old = schedules.save(Schedule.create(CREATOR, meeting()));
        members.join(old.id(), PARTICIPANT, ScheduleRole.EDITOR);

        assertThat(list.list(CREATOR, old.id(), null, 20).content()).isEmpty();

        members.markEdited(old.id(), PARTICIPANT, T0);

        assertThat(list.list(CREATOR, old.id(), null, 20).content())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.kind()).isEqualTo(ScheduleEditKind.LAST_EDIT);
                    assertThat(entry.editorId()).isEqualTo(PARTICIPANT);
                    assertThat(entry.at()).isEqualTo(T0);
                    assertThat(entry.changes()).isEmpty();
                });
    }

    private static ScheduleEditEntry edited(UUID scheduleId, int minutes, ScheduleEditField field) {
        return ScheduleEditEntry.edited(
                scheduleId, CREATOR, T0.plusSeconds(60L * minutes), List.of(new ScheduleEditChange(field, null, null)));
    }
}
