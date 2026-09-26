package com.jaeychoi.omnime.domain.schedule.sharing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 함께 보는 일정의 규칙. 소유자·편집 가능·보기만 가능이 각각 무엇을 할 수 있는지, 알림은 사람마다 따로이고 종류는 소유자만
 * 정하는지, 무엇이
 * "마지막 수정"이 되는지를 고정한다.
 */
class SharedScheduleTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    private static final UUID OWNER_CATEGORY = UUID.randomUUID();
    private static final UUID VIEWER_CATEGORY = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final UpdateSharedSchedule update = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            members,
            clock);
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ViewSchedule view = new ViewSchedule(access, schedules, members, links, clock);
    private final EditSharedSchedule edit = new EditSharedSchedule(access, members, clock);
    private final DeleteOrLeaveSchedule deleteOrLeave =
            new DeleteOrLeaveSchedule(access, new DeleteSchedule(schedules), members);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting()));

    {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        members.join(meeting.id(), VIEWER, ScheduleRole.VIEWER);
    }

    @Test
    void hidesTheScheduleFromPeopleWhoAreNotInIt() {
        assertThatThrownBy(() -> view.view(STRANGER, meeting.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThatThrownBy(() -> update.update(STRANGER, meeting.id(), titled("탈취")))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    /**
     * 함께하는 사람은 자기 알림으로 보고, 종류는 비어 있는 대신 소유자 종류의 성격만 받는다(이름·id는 소유자의 것). 예전에 골라 둔
     * 종류가 멤버 행에 남아 있어도 읽지 않는다. 소유자의 기기 캘린더 짝은 그 사람의 기기에 없는 이벤트라 비운다.
     */
    @Test
    void showsEachMemberTheirOwnRemindersAndOnlyTheOwnersCategoryType() {
        members.savePreferences(meeting.id(), VIEWER, VIEWER_CATEGORY, List.of(30));
        members.categoryTypes.put(OWNER_CATEGORY, "CHALLENGE");

        ViewedSchedule seen = view.view(VIEWER, meeting.id());

        assertThat(seen.schedule().categoryId()).isNull();
        assertThat(seen.ownerCategoryType()).isEqualTo("CHALLENGE");
        assertThat(seen.schedule().reminderMinutesBeforeList()).containsExactly(30);
        assertThat(seen.schedule().externalCalendar().isPresent()).isFalse();
        assertThat(seen.access().role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(seen.memberCount()).isEqualTo(2);
        assertThat(view.view(OWNER, meeting.id()).schedule().categoryId()).isEqualTo(OWNER_CATEGORY);
        assertThat(view.view(OWNER, meeting.id()).ownerCategoryType()).isNull();
    }

    /** 본 버전과 지금 버전이 다르면 아무것도 적지 않고, 먼저 바꾼 사람을 알린다. 버전을 보내지 않는 옛 앱은 나중 저장이 이긴다. */
    @Test
    void refusesAnEditMadeOnAStaleVersionAndNamesWhoChangedItFirst() {
        members.nicknames.put(EDITOR, "민수");
        long seen = members.versionOf(meeting.id()).orElseThrow();
        update.update(EDITOR, meeting.id(), titled("민수가 먼저"), seen);

        assertThatThrownBy(() -> update.update(OWNER, meeting.id(), titled("내가 나중"), seen))
                .isInstanceOfSatisfying(ScheduleChangedException.class, e -> {
                    assertThat(e.lastEdit()).isEqualTo(new LastEdit(EDITOR, NOW));
                    assertThat(e.lastEditorName()).isEqualTo("민수");
                });
        assertThat(schedules.findById(meeting.id()).orElseThrow().title()).isEqualTo("민수가 먼저");

        update.update(OWNER, meeting.id(), titled("옛 앱"), null);
        assertThat(schedules.findById(meeting.id()).orElseThrow().title()).isEqualTo("옛 앱");
    }

    @Test
    void letsAnEditorChangeTheSharedScheduleAndRecordsThemAsTheLastEditor() {
        Schedule changed = update.update(EDITOR, meeting.id(), titled("회의 4시로"));

        assertThat(changed.title()).isEqualTo("회의 4시로");
        assertThat(schedules.findById(meeting.id()).orElseThrow().title()).isEqualTo("회의 4시로");
        assertThat(view.view(OWNER, meeting.id()).lastEdit()).isEqualTo(new LastEdit(EDITOR, NOW));
    }

    /** 보기만 가능한 사람이 함께 보는 값까지 바꾸려 하면 아무것도 적지 않는다 — 카테고리만 반쯤 저장되지 않는다. */
    @Test
    void refusesAViewerWhoChangesTheSharedContentAndSavesNothing() {
        ScheduleUpdate both = new ScheduleUpdate(
                "몰래 바꾼 제목",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                VIEWER_CATEGORY,
                false,
                List.of(10),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false);

        assertThatThrownBy(() -> update.update(VIEWER, meeting.id(), both))
                .isInstanceOf(SchedulePermissionDeniedException.class)
                .extracting(e -> ((SchedulePermissionDeniedException) e).reason())
                .isEqualTo(SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        assertThat(members.find(meeting.id(), VIEWER).orElseThrow().categoryId())
                .isNull();
        assertThat(schedules.findById(meeting.id()).orElseThrow().title()).isEqualTo("주간 회의");
    }

    /** 알림은 그 사람의 것이라 보기만 가능해도 바꾼다. 보낸 종류는 적지 않는다. 일정은 그대로이고 마지막 수정도 아니다. */
    @Test
    void letsAViewerChangeOnlyTheirOwnRemindersAndIgnoresTheCategory() {
        ScheduleUpdate mine = new ScheduleUpdate(
                meeting.title(),
                null,
                meeting.startAt(),
                meeting.endAt(),
                false,
                "UTC",
                null,
                null,
                VIEWER_CATEGORY,
                false,
                List.of(10),
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                false);

        update.update(VIEWER, meeting.id(), mine);

        ScheduleMember viewer = members.find(meeting.id(), VIEWER).orElseThrow();
        assertThat(viewer.categoryId()).isNull();
        assertThat(viewer.reminderMinutesBeforeList()).containsExactly(10);
        Schedule stored = schedules.findById(meeting.id()).orElseThrow();
        assertThat(stored.categoryId()).isEqualTo(OWNER_CATEGORY);
        assertThat(stored.reminderMinutesBeforeList()).isEmpty();
        assertThat(members.lastEditOf(meeting.id())).isEmpty();
    }

    /** 종류는 소유자만 정한다 — 멤버가 소유자의 종류를 보내도 오류 없이 아무것도 적지 않는다(옛 앱이 보낼 수 있다). */
    @Test
    void ignoresACategoryAMemberSends() {
        ScheduleUpdate borrowed = new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                OWNER_CATEGORY,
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

        update.update(VIEWER, meeting.id(), borrowed);

        assertThat(members.find(meeting.id(), VIEWER).orElseThrow().categoryId())
                .isNull();
        assertThat(schedules.findById(meeting.id()).orElseThrow().categoryId()).isEqualTo(OWNER_CATEGORY);
    }

    /** 소유자가 자기 카테고리만 바꾼 것은 마지막 수정이 아니다. 앱은 PATCH에 모든 칸을 실어 보낸다. */
    @Test
    void doesNotCountAnOwnersCategoryChangeAsAnEdit() {
        UUID another = UUID.randomUUID();
        update.update(
                OWNER,
                meeting.id(),
                new ScheduleUpdate(
                        meeting.title(),
                        null,
                        meeting.startAt(),
                        meeting.endAt(),
                        false,
                        "UTC",
                        null,
                        null,
                        another,
                        false,
                        List.of(5),
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null,
                        false));

        assertThat(members.lastEditOf(meeting.id())).isEmpty();
    }

    /** 체크도 함께 보는 값이다. 편집 가능한 사람의 체크는 소유자 id로 적히고 마지막 수정이 된다. */
    @Test
    void runsAnEditorsCheckAsTheOwnerAndRecordsTheEdit() {
        UUID[] ranAs = new UUID[1];

        edit.run(EDITOR, meeting.id(), ownerId -> ranAs[0] = ownerId);

        assertThat(ranAs[0]).isEqualTo(OWNER);
        assertThat(members.lastEditOf(meeting.id())).contains(new LastEdit(EDITOR, NOW));
    }

    @Test
    void refusesAViewersCheck() {
        assertThatThrownBy(() -> edit.run(VIEWER, meeting.id(), ownerId -> {}))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThat(members.lastEditOf(meeting.id())).isEmpty();
    }

    /** 계열을 나누면 뒷부분도 같은 사람들과 함께 본다. */
    @Test
    void carriesTheMembersOverToTheTailOfASplitSeries() {
        Schedule tail = schedules.save(Schedule.create(OWNER, meeting()));

        edit.splitSeries(
                EDITOR,
                meeting.id(),
                titled("이후 전부"),
                (ownerId, shared) -> new com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits.Split(
                        java.util.Optional.of(meeting), tail));

        assertThat(members.membersOf(tail.id()))
                .extracting(ScheduleMember::userId)
                .containsExactlyInAnyOrder(EDITOR, VIEWER);
    }

    /** 옛 앱은 공유를 몰라 삭제만 부른다. 멤버의 삭제는 나가기다 — 다른 사람에게 일정은 그대로 남는다. */
    @Test
    void treatsAMembersDeleteAsLeaving() {
        deleteOrLeave.delete(EDITOR, meeting.id());

        assertThat(schedules.findById(meeting.id())).isPresent();
        assertThat(members.find(meeting.id(), EDITOR)).isEmpty();
        assertThatThrownBy(() -> view.view(EDITOR, meeting.id())).isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void deletesTheScheduleForEveryoneWhenTheOwnerDeletesIt() {
        deleteOrLeave.delete(OWNER, meeting.id());

        assertThat(schedules.findById(meeting.id())).isEmpty();
    }

    @Test
    void doesNotLetTheOwnerLeave() {
        assertThatThrownBy(() -> deleteOrLeave.leave(OWNER, meeting.id()))
                .isInstanceOf(OwnerCannotLeaveScheduleException.class);
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(
                title, null, null, null, null, null, null, null, null, false, null, null, null, null, null, null, false,
                null, false);
    }

    private static NewSchedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T06:00:00Z");
        return new NewSchedule(
                "주간 회의",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "UTC",
                null,
                null,
                OWNER_CATEGORY,
                List.of(),
                null,
                null,
                new ExternalCalendarLink("apple", "evt-1"),
                List.of());
    }
}
