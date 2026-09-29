package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkTokens;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 소유자가 사람을 관리하고 공유를 멈추는 규칙. 공유 목록의 순서·커서는 실제 Postgres에서 {@code JdbcMySharingTest}가 본다. */
class SharingManagementTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private final ManageScheduleMembers manage = new ManageScheduleMembers(
            access, links, ownerId -> new SharingAllowance(1, 3, List.of(Duration.ofHours(1)), 1));
    private final StopSharing stop = new StopSharing(access, links);
    private final CreateShareLink create = new CreateShareLink(
            access, links, ownerId -> new SharingAllowance(1, 3, List.of(Duration.ofHours(1)), 1), clock);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting("주간 회의")));

    {
        members.join(meeting.id(), FRIEND, ScheduleRole.VIEWER);
    }

    /** 체크만 가능은 소유자의 요금제가 허락할 때만 줄 수 있다 — 링크와 같은 목록이다. */
    @Test
    void handsOutTheCheckOnlyPlaceOnlyWhenThePlanAllowsIt() {
        assertThatThrownBy(() -> manage.changeRole(OWNER, meeting.id(), FRIEND, ScheduleRole.CHECKER))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.SHARE_OPTION_LIMIT));
        ManageScheduleMembers onPlus = new ManageScheduleMembers(
                access,
                links,
                ownerId -> new SharingAllowance(
                        1,
                        3,
                        List.of(Duration.ofHours(1)),
                        1,
                        List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR, ScheduleRole.CHECKER),
                        true,
                        true));

        onPlus.changeRole(OWNER, meeting.id(), FRIEND, ScheduleRole.CHECKER);

        assertThat(members.find(meeting.id(), FRIEND).orElseThrow().role()).isEqualTo(ScheduleRole.CHECKER);
    }

    @Test
    void letsTheOwnerChangeAMembersRole() {
        manage.changeRole(OWNER, meeting.id(), FRIEND, ScheduleRole.EDITOR);

        assertThat(members.find(meeting.id(), FRIEND).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThatThrownBy(() -> manage.changeRole(OWNER, meeting.id(), OTHER, ScheduleRole.EDITOR))
                .isInstanceOf(ScheduleMemberNotFoundException.class);
        assertThatThrownBy(() -> manage.changeRole(FRIEND, meeting.id(), FRIEND, ScheduleRole.EDITOR))
                .isInstanceOf(SchedulePermissionDeniedException.class);
    }

    /** 빼기는 이미 빠졌어도 성공이다. 소유자 자신은 뺄 수 없다. */
    @Test
    void letsTheOwnerRemoveAMemberButNotThemselves() {
        manage.remove(OWNER, meeting.id(), FRIEND);

        assertThatCode(() -> manage.remove(OWNER, meeting.id(), FRIEND)).doesNotThrowAnyException();
        assertThat(members.find(meeting.id(), FRIEND)).isEmpty();
        assertThatThrownBy(() -> manage.remove(OWNER, meeting.id(), OWNER))
                .isInstanceOf(ScheduleMemberNotFoundException.class);
    }

    /**
     * 공유를 멈추면 링크가 곧바로 지워지고(정리 작업을 기다리지 않는다 — 열면 404) 사람이 빠진다. 공유 중인 일정 수에서 빠져 다른
     * 일정을 공유할 자리가 생긴다.
     */
    @Test
    void stopsSharingDeletingEveryLinkAndFreesTheSlotForAnotherSchedule() {
        IssuedShareLink issued = create.create(OWNER, meeting.id(), null, null);
        Schedule dinner = schedules.save(Schedule.create(OWNER, meeting("저녁")));

        stop.stop(OWNER, meeting.id());
        stop.stop(OWNER, meeting.id());

        assertThat(members.membersOf(meeting.id())).isEmpty();
        assertThat(links.liveLinksOf(meeting.id(), NOW)).isEmpty();
        assertThat(links.findByTokenHash(ShareLinkTokens.hash(issued.token())))
                .as("the link is gone, not just revoked")
                .isEmpty();
        assertThat(schedules.findById(meeting.id()))
                .as("the owner's schedule stays")
                .isPresent();
        assertThat(create.create(OWNER, dinner.id(), null, null)).isNotNull();
        assertThatThrownBy(() -> stop.stop(FRIEND, meeting.id()))
                .as("a removed member no longer sees it")
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    private static NewSchedule meeting(String title) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(title, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }
}
