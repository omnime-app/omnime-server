package com.jaeychoi.omnime.domain.schedule.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 모임 일정의 권한 판단(설계 3절). 주인·멤버는 지금처럼, 그 밖의 멤버은 응답 기록·모임 자리·신청 받기로 보기 자리를 받거나
 * 404이고, 끝난 모임은 모두 보기만, 삭제 대기 모임은 모두 404다.
 */
class TeamScheduleAccessTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID CREATOR = UUID.randomUUID();
    private static final UUID PARTICIPANT = UUID.randomUUID();
    private static final UUID TEAMMATE = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    private final ViewSchedule view =
            new ViewSchedule(access, schedules, members, new InMemoryShareLinks(schedules, members), clock);
    private final UpdateSharedSchedule update = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            members,
            clock);
    private final EditSharedSchedule edit = new EditSharedSchedule(access, members, clock);
    private final DeleteOrLeaveSchedule deleteOrLeave =
            new DeleteOrLeaveSchedule(access, new DeleteSchedule(schedules), members);

    private final UUID team = teams.team("디자인팀", LEADER);
    private final Schedule review = schedules.save(Schedule.create(CREATOR, review()));

    {
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, PARTICIPANT, TeamMemberRole.MEMBER);
        teams.join(team, TEAMMATE, TeamMemberRole.MEMBER);
        members.join(review.id(), PARTICIPANT, ScheduleRole.EDITOR);
    }

    @Test
    void givesTheCreatorAndParticipantsTheirUsualRoles() {
        selectedOnly(false);

        assertThat(access.of(CREATOR, review.id()))
                .isEqualTo(new ScheduleAccess(
                        review.id(), CREATOR, ScheduleRole.OWNER, false, Optional.of(MyPlace.CREATOR)));
        assertThat(access.of(PARTICIPANT, review.id()))
                .isEqualTo(new ScheduleAccess(
                        review.id(), CREATOR, ScheduleRole.EDITOR, false, Optional.of(MyPlace.PARTICIPANT)));
    }

    @Test
    void letsAnInvitedTeammateSeeTheScheduleWithoutAMemberRow() {
        selectedOnly(false);
        answer(TEAMMATE, TeamRequestKind.INVITE, TeamRequestStatus.PENDING);

        ViewedSchedule seen = view.view(TEAMMATE, review.id());

        assertThat(seen.access().role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(seen.access().teamPlace()).contains(MyPlace.INVITED);
        assertThat(seen.access().isTeamVisitor()).isTrue();
        assertThat(seen.access().ownerId()).isEqualTo(CREATOR);
        assertThat(seen.schedule().categoryId()).isNull();
        assertThat(seen.schedule().reminderMinutesBeforeList()).isEmpty();
        assertThat(seen.hidden().isEmpty()).isTrue();
    }

    @Test
    void placesTeammatesByTheirAnswers() {
        selectedOnly(true);
        UUID declined = teammate();
        UUID applied = teammate();
        UUID applyDeclined = teammate();
        answer(declined, TeamRequestKind.INVITE, TeamRequestStatus.DECLINED);
        answer(applied, TeamRequestKind.APPLY, TeamRequestStatus.PENDING);
        answer(applyDeclined, TeamRequestKind.APPLY, TeamRequestStatus.DECLINED);

        assertThat(placeOf(declined)).isEqualTo(MyPlace.DECLINED);
        assertThat(placeOf(applied)).isEqualTo(MyPlace.APPLIED);
        assertThat(placeOf(applyDeclined)).isEqualTo(MyPlace.APPLY_DECLINED);
        assertThat(placeOf(TEAMMATE)).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(access.of(TEAMMATE, review.id()).role()).isEqualTo(ScheduleRole.VIEWER);
    }

    /** 신청을 받지 않는 일정에서 요청도 받지 않은 멤버에게는 없는 일정이고, 모임장은 보기만 한다. */
    @Test
    void hidesAClosedScheduleFromUninvitedTeammatesButLetsTheLeaderView() {
        selectedOnly(false);

        assertThatThrownBy(() -> view.view(TEAMMATE, review.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThat(placeOf(LEADER)).isEqualTo(MyPlace.VIEW_ONLY);
        assertThat(view.view(LEADER, review.id()).access().role()).isEqualTo(ScheduleRole.VIEWER);
    }

    @Test
    void hidesTheScheduleFromPeopleOutsideTheTeam() {
        selectedOnly(true);
        answer(STRANGER, TeamRequestKind.INVITE, TeamRequestStatus.PENDING);

        assertThatThrownBy(() -> view.view(STRANGER, review.id())).isInstanceOf(ScheduleNotFoundException.class);
    }

    /** 보기 자리는 멤버 줄이 없다 — 고치기·체크·지우기·나가기는 403 보기만이고, 아무것도 적지 않는다. */
    @Test
    void refusesWritesFromAVisitor() {
        selectedOnly(true);

        assertThatThrownBy(() -> update.update(TEAMMATE, review.id(), titled("가로채기")))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.VIEW_ONLY));
        assertThatThrownBy(() -> edit.check(TEAMMATE, review.id(), ownerId -> {}))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThatThrownBy(() -> deleteOrLeave.delete(TEAMMATE, review.id()))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.VIEW_ONLY));
        assertThatThrownBy(() -> deleteOrLeave.leave(TEAMMATE, review.id()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThat(schedules.findById(review.id()).orElseThrow().title()).isEqualTo("디자인 리뷰");
    }

    /** 끝난 모임: 자리는 그대로 주되 모두 보기만이다 — 주인의 고치기·지우기와 멤버의 고치기·체크가 막힌다. */
    @Test
    void capsEveryoneToReadOnlyWhenTheTeamHasEnded() {
        selectedOnly(true);
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);

        assertThat(access.of(CREATOR, review.id()).readOnly()).isTrue();
        assertThat(access.of(CREATOR, review.id()).canEdit()).isFalse();
        assertThat(placeOf(TEAMMATE)).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(view.view(PARTICIPANT, review.id()).schedule().title()).isEqualTo("디자인 리뷰");
        assertReadOnly(() -> update.update(CREATOR, review.id(), titled("끝난 뒤")));
        assertReadOnly(() -> update.update(PARTICIPANT, review.id(), titled("끝난 뒤")));
        assertReadOnly(() -> edit.check(PARTICIPANT, review.id(), ownerId -> {}));
        assertReadOnly(() -> deleteOrLeave.delete(CREATOR, review.id()));
        assertThat(schedules.findById(review.id())).isPresent();
        assertThat(schedules.findById(review.id()).orElseThrow().title()).isEqualTo("디자인 리뷰");
    }

    /** 끝난 모임에서도 자기 알림은 바꿀 수 있다 — 함께 보는 값이 아니다. */
    @Test
    void stillLetsTheCreatorChangeTheirOwnRemindersAfterTheTeamHasEnded() {
        selectedOnly(true);
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);

        Schedule changed = update.update(CREATOR, review.id(), reminders(List.of(30)));

        assertThat(changed.reminderMinutesBeforeList()).containsExactly(30);
    }

    /**
     * 근무는 내용이 보기만이어도 그 근무의 주인은 자기 알림을 바꾼다(2026-10-31 사용자). 근무에 멤버 줄이 없는 사람(모임장·다른 멤버)은 바꿀 알림이 없고,
     * 끝난 모임의 근무는 끝난 모임의 일정처럼 보기만이다.
     */
    @Test
    void letsOnlyTheShiftsOwnPersonChangeTheirRemindersOnAShift() {
        records.attach(new ScheduleTeam(
                review.id(),
                CREATOR,
                team,
                TeamAudience.SELECTED,
                false,
                null,
                TeamCategoryType.PLAIN,
                null,
                false,
                UUID.randomUUID()));

        ScheduleAccess mine = access.of(CREATOR, review.id());
        assertThat(mine.readOnly()).isTrue();
        assertThat(mine.canEdit()).isFalse();
        assertThat(mine.canChangeOwnTeamReminders()).isTrue();
        for (UUID other : List.of(LEADER, TEAMMATE)) {
            assertThat(ownRemindersOpenTo(other)).as("남의 근무 알림").isFalse();
        }

        teams.changeStatus(team, TeamLifecycle.ARCHIVED);

        assertThat(access.of(CREATOR, review.id()).canChangeOwnTeamReminders())
                .as("끝난 모임의 근무")
                .isFalse();
    }

    @Test
    void hidesTheScheduleFromEveryoneWhileTheTeamAwaitsDeletion() {
        selectedOnly(true);
        records.hide(review.id(), NOW);

        for (UUID anyone : List.of(CREATOR, PARTICIPANT, LEADER, TEAMMATE)) {
            assertThatThrownBy(() -> access.of(anyone, review.id())).isInstanceOf(ScheduleNotFoundException.class);
        }
    }

    @Test
    void hidesTheScheduleWhenTheTeamIsPendingDeletionEvenBeforeItIsMarkedHidden() {
        selectedOnly(true);
        teams.changeStatus(team, TeamLifecycle.PENDING_DELETE);

        assertThatThrownBy(() -> access.of(CREATOR, review.id())).isInstanceOf(ScheduleNotFoundException.class);
    }

    /** 모임 일정에는 만든 사람에게도 종류가 없다 — 보내도 적지 않는다. */
    @Test
    void neverGivesATeamScheduleACategory() {
        selectedOnly(true);

        Schedule changed = update.update(CREATOR, review.id(), categorised(UUID.randomUUID()));

        assertThat(changed.categoryId()).isNull();
        assertThat(view.view(CREATOR, review.id()).schedule().categoryId()).isNull();
    }

    /** 모임 일정의 색은 모임 색이다 — 주인도 멤버도 보내도 적지 않는다. 함께 보낸 다른 칸은 적는다. */
    @Test
    void neverGivesATeamScheduleItsOwnColor() {
        selectedOnly(true);

        Schedule byCreator = update.update(CREATOR, review.id(), coloured("주인이 바꿈"));
        Schedule byParticipant = update.update(PARTICIPANT, review.id(), coloured("멤버가 바꿈"));

        assertThat(byCreator.color()).isNull();
        assertThat(byCreator.title()).isEqualTo("주인이 바꿈");
        assertThat(byParticipant.color()).isNull();
        assertThat(byParticipant.title()).isEqualTo("멤버가 바꿈");
    }

    /** 모임 일정이 아닌 일정은 그대로다 — 남의 일정은 404, 주인은 종류를 고친다. */
    @Test
    void leavesOrdinarySchedulesAlone() {
        UUID category = UUID.randomUUID();

        assertThatThrownBy(() -> access.of(TEAMMATE, review.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThat(update.update(CREATOR, review.id(), categorised(category)).categoryId())
                .isEqualTo(category);
        assertThat(access.of(CREATOR, review.id()).teamPlace()).isEmpty();
    }

    /**
     * 참여자 편집이 꺼진 일정(2026-10-09): 참여자는 체크만 한다 — 완료·자기 알림은 되고 내용은 403 체크만이다. 멤버 줄은 편집 그대로다.
     * 주인은 그대로 주인이다.
     */
    @Test
    void capsParticipantsToCheckingWhenTheyMayNotEdit() {
        closedToEdits();

        assertThat(access.of(PARTICIPANT, review.id()))
                .isEqualTo(new ScheduleAccess(
                        review.id(), CREATOR, ScheduleRole.CHECKER, false, Optional.of(MyPlace.PARTICIPANT)));
        assertThat(members.accessOf(review.id(), PARTICIPANT).orElseThrow().role())
                .isEqualTo(ScheduleRole.EDITOR);
        assertThatThrownBy(() -> update.update(PARTICIPANT, review.id(), titled("가로채기")))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.CHECK_ONLY));
        assertThatThrownBy(() -> edit.edit(PARTICIPANT, review.id(), ownerId -> ownerId))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThat(schedules.findById(review.id()).orElseThrow().title()).isEqualTo("디자인 리뷰");

        edit.check(PARTICIPANT, review.id(), ownerId -> {});
        update.update(PARTICIPANT, review.id(), reminders(List.of(10)));
        assertThat(members.membersOf(review.id()).getFirst().reminderMinutesBeforeList())
                .containsExactly(10);
        assertThat(access.of(CREATOR, review.id()).role()).isEqualTo(ScheduleRole.OWNER);
        assertThat(update.update(CREATOR, review.id(), titled("주인이 고침")).title())
                .isEqualTo("주인이 고침");
    }

    /** 켜면 참여자도 고친다 — 멤버 줄을 고쳐 쓰지 않고 판단만 달라진다. 끄면 다시 체크만이다. */
    @Test
    void letsParticipantsEditOnceTheOwnerAllowsIt() {
        closedToEdits();
        ChangeParticipantsCanEdit toggle = new ChangeParticipantsCanEdit(access, records);

        toggle.change(CREATOR, review.id(), true);

        assertThat(access.of(PARTICIPANT, review.id()).role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(update.update(PARTICIPANT, review.id(), titled("함께 고침")).title())
                .isEqualTo("함께 고침");

        toggle.change(CREATOR, review.id(), false);

        assertThat(access.of(PARTICIPANT, review.id()).role()).isEqualTo(ScheduleRole.CHECKER);
    }

    /** 켜고 끄기는 주인만 — 참여자·모임장(보기만)·요청받은 사람은 403, 끝난 모임은 주인도 보기만이다. */
    @Test
    void onlyTheOwnerChangesWhetherParticipantsMayEdit() {
        closedToEdits();
        answer(TEAMMATE, TeamRequestKind.INVITE, TeamRequestStatus.PENDING);
        ChangeParticipantsCanEdit toggle = new ChangeParticipantsCanEdit(access, records);

        for (UUID notOwner : List.of(PARTICIPANT, LEADER, TEAMMATE)) {
            assertThatThrownBy(() -> toggle.change(notOwner, review.id(), true))
                    .isInstanceOf(SchedulePermissionDeniedException.class);
        }
        assertThatThrownBy(() -> toggle.change(STRANGER, review.id(), true))
                .isInstanceOf(ScheduleNotFoundException.class);
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);
        assertReadOnly(() -> toggle.change(CREATOR, review.id(), true));
        assertThat(records.teamOf(review.id()).orElseThrow().participantsCanEdit())
                .isFalse();
    }

    /** 모임장이 참여하지 않는 일정을 보거나 요청받은 사람이 볼 때는 설정과 상관없이 보기만이다 — 켜도 편집이 되지 않는다. */
    @Test
    void neverLetsNonParticipantsEditEvenWhenParticipantsMay() {
        records.attach(review.id(), CREATOR, team, TeamAudience.SELECTED, false, TeamCategoryType.PLAIN, true);
        answer(TEAMMATE, TeamRequestKind.INVITE, TeamRequestStatus.PENDING);

        assertThat(access.of(LEADER, review.id()).role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(access.of(TEAMMATE, review.id()).role()).isEqualTo(ScheduleRole.VIEWER);
        assertThatThrownBy(() -> update.update(LEADER, review.id(), titled("모임장이 고침")))
                .isInstanceOf(SchedulePermissionDeniedException.class);
    }

    /** 목록의 공유 표시와 공유 화면의 사람도 권한 판단과 같은 자리를 싣는다. */
    @Test
    void showsTheCappedRoleOnListsToo() {
        closedToEdits();

        assertThat(view.badgesOf(PARTICIPANT, List.of(review)).get(review.id()).role())
                .isEqualTo(ScheduleRole.CHECKER);
        assertThat(access.grantedRoles(members.membersOf(review.id())))
                .extracting(ScheduleMember::role)
                .containsExactly(ScheduleRole.CHECKER);
    }

    private void closedToEdits() {
        records.attach(review.id(), CREATOR, team, TeamAudience.SELECTED, false, TeamCategoryType.PLAIN, false);
    }

    private void selectedOnly(boolean applyOpen) {
        records.attach(review.id(), CREATOR, team, TeamAudience.SELECTED, applyOpen);
    }

    private UUID teammate() {
        UUID user = UUID.randomUUID();
        teams.join(team, user, TeamMemberRole.MEMBER);
        return user;
    }

    private void answer(UUID user, TeamRequestKind kind, TeamRequestStatus status) {
        TeamScheduleRequest pending = TeamScheduleRequest.pending(review.id(), user, kind, null, NOW);
        records.save(status == TeamRequestStatus.PENDING ? pending : pending.decided(status, user, NOW));
    }

    private boolean ownRemindersOpenTo(UUID user) {
        try {
            return access.of(user, review.id()).canChangeOwnTeamReminders();
        } catch (com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException hidden) {
            return false;
        }
    }

    private MyPlace placeOf(UUID user) {
        return access.of(user, review.id()).teamPlace().orElseThrow();
    }

    private static void assertReadOnly(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.READ_ONLY));
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(
                title, null, null, null, null, null, null, null, null, false, null, null, null, null, null, null, false,
                null, false);
    }

    private static ScheduleUpdate reminders(List<Integer> minutes) {
        return new ScheduleUpdate(
                null, null, null, null, null, null, null, null, null, false, minutes, null, null, null, null, null,
                false, null, false);
    }

    private static ScheduleUpdate coloured(String title) {
        return new ScheduleUpdate(
                title, null, null, null, null, null, null, "#FF8A00", null, false, null, null, null, null, null, null,
                false, null, false);
    }

    private static ScheduleUpdate categorised(UUID categoryId) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                categoryId,
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false);
    }

    private static NewSchedule review() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-10-07T06:00:00Z");
        return new NewSchedule("디자인 리뷰", null, startAt, startAt.plusHours(1), false, "UTC", null, null, List.of());
    }
}
