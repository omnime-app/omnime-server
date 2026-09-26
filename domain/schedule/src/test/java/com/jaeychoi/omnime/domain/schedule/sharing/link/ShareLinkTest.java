package com.jaeychoi.omnime.domain.schedule.sharing.link;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 초대 링크의 규칙 — 누가 만들고 끌 수 있는지, 한도, 참여할 때의 자리·권한, 끝나거나 꺼진 링크. 동시에 들어올 때 자리를 넘지
 * 않는 것은 실제 Postgres에서 {@code JdbcShareLinksTest}가 본다.
 */
class ShareLinkTest {

    private static final Instant NOW = Instant.parse("2026-09-26T03:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final UUID SECOND = UUID.randomUUID();
    private static final Duration HOUR = Duration.ofHours(1);

    private final MutableClock clock = new MutableClock(NOW);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members);
    private SharingAllowance allowance = new SharingAllowance(10, 3, List.of(HOUR), 1);
    private final SharingAllowances allowances = ownerId -> allowance;

    private final CreateShareLink create = new CreateShareLink(access, links, allowances, clock);
    private final PreviewShareLink preview = new PreviewShareLink(links, schedules, members, allowances, clock);
    private final AcceptShareLink accept = new AcceptShareLink(links, allowances, clock);
    private final RevokeShareLink revoke = new RevokeShareLink(access, links, clock);
    private final ChangeShareLinkRole changeRole = new ChangeShareLinkRole(access, links, clock);
    private final GetScheduleSharing sharing = new GetScheduleSharing(access, members, links, allowances, clock);

    private final Schedule meeting = schedules.save(Schedule.create(OWNER, meeting("주간 회의")));

    @Test
    void letsTheOwnerCreateALinkThatLastsTheDefaultDuration() {
        IssuedShareLink issued = create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);

        assertThat(issued.token()).hasSize(43);
        assertThat(issued.link().expiresAt()).isEqualTo(NOW.plus(HOUR));
        assertThat(issued.link().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(links.findByTokenHash(ShareLinkTokens.hash(issued.token()))).contains(issued.link());
    }

    /** 공유 버튼은 보기만 가능 · 기본 기간으로 만들고, 다시 눌러도 같은 링크를 보여 준다. 끝나면 새로 만든다. */
    @Test
    void sharesWithViewOnlyByDefaultAndShowsTheSameLinkUntilItEnds() {
        IssuedShareLink first = create.share(OWNER, meeting.id());
        IssuedShareLink again = create.share(OWNER, meeting.id());

        assertThat(first.link().role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(first.link().expiresAt()).isEqualTo(NOW.plus(HOUR));
        assertThat(again.token()).isEqualTo(first.token());
        assertThat(links.liveLinksOf(meeting.id(), NOW)).hasSize(1);

        clock.advance(HOUR);
        assertThat(create.share(OWNER, meeting.id()).token()).isNotEqualTo(first.token());
    }

    @Test
    void refusesTheShareButtonOnceTheSharedSchedulesAreFull() {
        allowance = new SharingAllowance(1, 3, List.of(HOUR), 1);
        create.share(OWNER, meeting.id());
        Schedule other = schedules.save(Schedule.create(OWNER, meeting("저녁")));

        assertThatThrownBy(() -> create.share(OWNER, other.id()))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.SHARED_SCHEDULE_LIMIT));
    }

    @Test
    void handsOutViewOnlyWhenNoRoleIsGiven() {
        assertThat(create.create(OWNER, meeting.id(), null, null).link().role()).isEqualTo(ScheduleRole.VIEWER);
    }

    /** 켜진 링크의 권한만 바뀐다. 주소는 그대로이고, 이미 들어온 사람의 자리는 그대로다. */
    @Test
    void changesALiveLinksRoleKeepingItsAddressAndThePeopleAlreadyIn() {
        IssuedShareLink issued = create.share(OWNER, meeting.id());
        accept.accept(FRIEND, issued.token());

        IssuedShareLink changed =
                changeRole.change(OWNER, meeting.id(), issued.link().id(), ScheduleRole.EDITOR);
        accept.accept(SECOND, issued.token());

        assertThat(changed.token()).isEqualTo(issued.token());
        assertThat(changed.link().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(members.find(meeting.id(), FRIEND).orElseThrow().role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(members.find(meeting.id(), SECOND).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThatThrownBy(() ->
                        changeRole.change(FRIEND, meeting.id(), issued.link().id(), ScheduleRole.VIEWER))
                .isInstanceOf(SchedulePermissionDeniedException.class);

        clock.advance(HOUR);
        assertThatThrownBy(() ->
                        changeRole.change(OWNER, meeting.id(), issued.link().id(), ScheduleRole.VIEWER))
                .isInstanceOf(ShareLinkGoneException.class);
    }

    @Test
    void letsOnlyTheOwnerHandOutLinks() {
        members.join(meeting.id(), FRIEND, ScheduleRole.EDITOR);

        assertThatThrownBy(() -> create.create(FRIEND, meeting.id(), ScheduleRole.VIEWER, null))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThatThrownBy(() -> create.create(SECOND, meeting.id(), ScheduleRole.VIEWER, null))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void refusesADurationThePlanDoesNotOffer() {
        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, Duration.ofDays(7)))
                .isInstanceOf(ShareLinkDurationNotAllowedException.class);
    }

    @Test
    void refusesToShareAnImportedSchedule() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T10:00:00+09:00");
        Schedule imported = schedules.save(Schedule.imported(
                OWNER,
                new ImportedScheduleContent("예약", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver-booking", null, "네이버 예약", "b-1")));

        assertThatThrownBy(() -> create.create(OWNER, imported.id(), ScheduleRole.VIEWER, null))
                .isInstanceOf(ReadOnlyScheduleException.class);
    }

    @Test
    void capsTheLinksKeptOnAtOnceForOneSchedule() {
        create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);

        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.SHARE_LINK_LIMIT));

        clock.advance(HOUR);
        assertThat(create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null))
                .isNotNull();
    }

    /** 공유 중인 일정 수는 새로 공유를 시작할 때만 본다. 이미 사람이 있는 일정에 링크를 다시 만드는 것은 수를 늘리지 않는다. */
    @Test
    void capsHowManySchedulesAreSharedButNotANewLinkOnOneAlreadyShared() {
        allowance = new SharingAllowance(1, 3, List.of(HOUR), 1);
        IssuedShareLink first = create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);
        accept.accept(FRIEND, first.token());
        Schedule other = schedules.save(Schedule.create(OWNER, meeting("저녁")));

        assertThatThrownBy(() -> create.create(OWNER, other.id(), ScheduleRole.EDITOR, null))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                        .isEqualTo(PlanLimit.SHARED_SCHEDULE_LIMIT));

        clock.advance(HOUR);
        assertThat(create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null))
                .isNotNull();
    }

    /** 들어온 사람은 링크의 자리로, 카테고리 없이 들어온다. */
    @Test
    void joinsWithTheLinksRoleAndNoCategory() {
        IssuedShareLink issued = create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null);

        AcceptedShareLink accepted = accept.accept(FRIEND, issued.token());

        assertThat(accepted).isEqualTo(new AcceptedShareLink(meeting.id(), true, ScheduleRole.VIEWER));
        ScheduleMember joined = members.find(meeting.id(), FRIEND).orElseThrow();
        assertThat(joined.role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(joined.categoryId()).isNull();
    }

    /** 이미 함께하는 사람이 다른 링크를 눌러도 자리가 바뀌지 않는다 — 링크가 권한을 올려 주지 않는다. */
    @Test
    void keepsAnExistingMembersPlaceAndLetsTheOwnerThroughWithoutJoining() {
        allowance = new SharingAllowance(10, 3, List.of(HOUR), 2);
        accept.accept(
                FRIEND,
                create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null).token());
        String editorLink =
                create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null).token();

        assertThat(accept.accept(FRIEND, editorLink))
                .isEqualTo(new AcceptedShareLink(meeting.id(), false, ScheduleRole.VIEWER));
        assertThat(accept.accept(OWNER, editorLink))
                .isEqualTo(new AcceptedShareLink(meeting.id(), false, ScheduleRole.OWNER));
        assertThat(members.membersOf(meeting.id())).hasSize(1);
    }

    @Test
    void turnsAwayThePersonAfterTheLastSeat() {
        allowance = new SharingAllowance(10, 1, List.of(HOUR), 1);
        String token =
                create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null).token();
        accept.accept(FRIEND, token);

        assertThatThrownBy(() -> accept.accept(SECOND, token)).isInstanceOf(ShareSeatsFullException.class);
    }

    @Test
    void refusesAnExpiredOrRevokedLinkWithTheReason() {
        allowance = new SharingAllowance(10, 3, List.of(HOUR), 2);
        IssuedShareLink expiring = create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);
        IssuedShareLink revoked = create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);
        revoke.revoke(OWNER, meeting.id(), revoked.link().id());

        assertThatThrownBy(() -> accept.accept(FRIEND, revoked.token()))
                .isInstanceOfSatisfying(ShareLinkGoneException.class, e -> assertThat(e.reason())
                        .isEqualTo(ShareLinkGoneException.Reason.REVOKED));

        clock.advance(HOUR);
        assertThatThrownBy(() -> preview.preview(FRIEND, expiring.token()))
                .isInstanceOfSatisfying(ShareLinkGoneException.class, e -> assertThat(e.reason())
                        .isEqualTo(ShareLinkGoneException.Reason.EXPIRED));
        assertThatThrownBy(() -> accept.accept(FRIEND, "없는-토큰")).isInstanceOf(ShareLinkNotFoundException.class);
    }

    @Test
    void previewsTheScheduleWithTheSeatsAndWhetherIAmAlreadyIn() {
        allowance = new SharingAllowance(10, 1, List.of(HOUR), 1);
        String token =
                create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null).token();
        members.nicknames.put(OWNER, "재용");

        ShareLinkPreview before = preview.preview(FRIEND, token);
        accept.accept(FRIEND, token);
        ShareLinkPreview after = preview.preview(FRIEND, token);

        assertThat(before.schedule().title()).isEqualTo("주간 회의");
        assertThat(before.ownerName()).isEqualTo("재용");
        assertThat(before.myRole()).isNull();
        assertThat(before.seatsUsed()).isZero();
        assertThat(after.myRole()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(after.seatsUsed()).isEqualTo(after.seatsLimit());
        assertThat(preview.preview(OWNER, token).myRole()).isEqualTo(ScheduleRole.OWNER);
    }

    @Test
    void letsOnlyTheOwnerRevokeALink() {
        String token =
                create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null).token();
        accept.accept(FRIEND, token);
        UUID linkId =
                links.findByTokenHash(ShareLinkTokens.hash(token)).orElseThrow().id();

        assertThatThrownBy(() -> revoke.revoke(FRIEND, meeting.id(), linkId))
                .isInstanceOf(SchedulePermissionDeniedException.class);
        assertThatThrownBy(() -> revoke.revoke(OWNER, meeting.id(), UUID.randomUUID()))
                .isInstanceOf(ShareLinkNotFoundException.class);

        revoke.revoke(OWNER, meeting.id(), linkId);
        revoke.revoke(OWNER, meeting.id(), linkId);

        assertThat(links.liveLinksOf(meeting.id(), NOW)).isEmpty();
        assertThat(members.find(meeting.id(), FRIEND))
                .as("people already in stay")
                .isPresent();
    }

    /** 소유자는 사람·링크·한도를, 함께하는 사람은 사람만 본다. */
    @Test
    void showsTheOwnerLinksAndLimitsButMembersOnlyThePeople() {
        String token =
                create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null).token();
        accept.accept(FRIEND, token);

        ScheduleSharing owners = sharing.get(OWNER, meeting.id());
        ScheduleSharing friends = sharing.get(FRIEND, meeting.id());

        assertThat(owners.people())
                .extracting(SharedMember::userId, SharedMember::role)
                .containsExactly(tuple(OWNER, ScheduleRole.OWNER), tuple(FRIEND, ScheduleRole.VIEWER));
        assertThat(owners.links()).extracting(IssuedShareLink::token).containsExactly(token);
        assertThat(owners.allowance()).isEqualTo(allowance);
        assertThat(friends.people()).hasSize(2);
        assertThat(friends.links()).isEmpty();
        assertThat(friends.allowance()).isNull();
        assertThatThrownBy(() -> sharing.get(SECOND, meeting.id())).isInstanceOf(ScheduleNotFoundException.class);
    }

    private static NewSchedule meeting(String title) {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return new NewSchedule(
                title, "안건 정리", startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    /** 시험 안에서 시간을 흘려 보낸다. */
    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
