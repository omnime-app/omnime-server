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
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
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
    private final EditShareLink editLink = new EditShareLink(access, links, allowances, clock);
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
                editLink.changeRole(OWNER, meeting.id(), issued.link().id(), ScheduleRole.EDITOR);
        accept.accept(SECOND, issued.token());

        assertThat(changed.token()).isEqualTo(issued.token());
        assertThat(changed.link().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(members.find(meeting.id(), FRIEND).orElseThrow().role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(members.find(meeting.id(), SECOND).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThatThrownBy(() ->
                        editLink.changeRole(FRIEND, meeting.id(), issued.link().id(), ScheduleRole.VIEWER))
                .isInstanceOf(SchedulePermissionDeniedException.class);

        clock.advance(HOUR);
        assertThatThrownBy(() ->
                        editLink.changeRole(OWNER, meeting.id(), issued.link().id(), ScheduleRole.VIEWER))
                .isInstanceOf(ShareLinkGoneException.class);
    }

    /**
     * 공유 버튼이 기본값으로 만든 링크의 인원을 고친다. 이 링크로 들어와 함께하는 사람보다 적게는 못 하고, 그 수 + 남은 자리까지다.
     * 제한을 풀면 일정 한도까지 받는다.
     */
    @Test
    void changesALinksSeatsButNeverBelowThePeopleAlreadyInThroughIt() {
        IssuedShareLink issued = create.share(OWNER, meeting.id());
        accept.accept(FRIEND, issued.token());
        accept.accept(SECOND, issued.token());
        UUID linkId = issued.link().id();

        assertThat(editLink.edit(OWNER, meeting.id(), linkId, seats(2)).link().maxJoins())
                .isEqualTo(2);
        assertThatThrownBy(() -> editLink.edit(OWNER, meeting.id(), linkId, seats(1)))
                .isInstanceOf(InvalidShareLinkException.class);
        assertThatThrownBy(() -> editLink.edit(OWNER, meeting.id(), linkId, seats(4)))
                .as("2 in + 1 seat left of 3")
                .isInstanceOf(InvalidShareLinkException.class);
        assertThat(editLink.edit(OWNER, meeting.id(), linkId, seats(3)).link().maxJoins())
                .isEqualTo(3);

        ShareLinkChange unlimited = new ShareLinkChange(null, null, null, null, true, null, false);
        assertThat(editLink.edit(OWNER, meeting.id(), linkId, unlimited).link().maxJoins())
                .isNull();
    }

    /** 기간을 고치면 지금부터 다시 센다. 요금제에 없는 기간·끄기 전까지는 막는다. */
    @Test
    void changesALinksDurationCountingFromNow() {
        Duration day = Duration.ofDays(1);
        allowance = new SharingAllowance(1, 3, List.of(HOUR, day), 1);
        IssuedShareLink issued = create.share(OWNER, meeting.id());
        clock.advance(Duration.ofMinutes(30));

        ShareLinkChange toDay = new ShareLinkChange(null, null, null, null, false, day, false);
        IssuedShareLink changed =
                editLink.edit(OWNER, meeting.id(), issued.link().id(), toDay);

        assertThat(changed.token()).isEqualTo(issued.token());
        assertThat(changed.link().expiresAt())
                .isEqualTo(NOW.plus(Duration.ofMinutes(30)).plus(day));
        assertThatThrownBy(() -> editLink.edit(
                        OWNER,
                        meeting.id(),
                        issued.link().id(),
                        new ShareLinkChange(null, null, null, null, false, Duration.ofDays(7), false)))
                .isInstanceOf(ShareLinkDurationNotAllowedException.class);
        assertThatThrownBy(() -> editLink.edit(
                        OWNER,
                        meeting.id(),
                        issued.link().id(),
                        new ShareLinkChange(null, null, null, null, false, null, true)))
                .isInstanceOf(PlanLimitExceededException.class);
    }

    private static ShareLinkChange seats(int seats) {
        return new ShareLinkChange(null, null, null, seats, false, null, false);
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

    /** 켜진 링크가 여럿이면 공유 버튼은 가장 최근에 만든 것을 보여 준다. */
    @Test
    void sharesTheNewestLiveLinkWhenSeveralAreOn() {
        allowance = plus(3);
        create.create(OWNER, meeting.id(), ScheduleRole.EDITOR, null);
        clock.advance(Duration.ofMinutes(1));
        IssuedShareLink newest = create.create(OWNER, meeting.id(), ScheduleRole.VIEWER, null);

        assertThat(create.share(OWNER, meeting.id()).token()).isEqualTo(newest.token());
    }

    /** 무료는 체크만 가능·가림·무기한을 만들지도, 링크나 사람을 그 자리로 바꾸지도 못한다. */
    @Test
    void refusesTheOptionsTheOwnersPlanDoesNotAllow() {
        IssuedShareLink issued = create.share(OWNER, meeting.id());
        members.join(meeting.id(), FRIEND, ScheduleRole.VIEWER);

        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), ScheduleRole.CHECKER, null))
                .satisfies(ShareLinkTest::isOptionLimit);
        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), options(null, null, true, null)))
                .satisfies(ShareLinkTest::isOptionLimit);
        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), options(null, null, false, HiddenField.MEMO)))
                .satisfies(ShareLinkTest::isOptionLimit);
        assertThatThrownBy(() ->
                        editLink.changeRole(OWNER, meeting.id(), issued.link().id(), ScheduleRole.CHECKER))
                .satisfies(ShareLinkTest::isOptionLimit);
    }

    /** 인원은 1명부터 일정에 남은 자리까지다. */
    @Test
    void acceptsSeatsFromOneUpToThePlacesLeft() {
        allowance = plus(3);
        members.join(meeting.id(), FRIEND, ScheduleRole.VIEWER);

        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), options(null, 3, false, null)))
                .isInstanceOfSatisfying(InvalidShareLinkException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidShareLinkException.Reason.SEATS_OUT_OF_RANGE));
        assertThatThrownBy(() -> create.create(OWNER, meeting.id(), options(null, 0, false, null)))
                .isInstanceOf(InvalidShareLinkException.class);
        assertThat(create.create(OWNER, meeting.id(), options(null, 2, false, null))
                        .link()
                        .maxJoins())
                .isEqualTo(2);
    }

    /** 링크의 인원이 차면 일정에 자리가 남아도 막힌다. 그 링크로 들어온 사람이 나가면 자리가 돌아온다. */
    @Test
    void closesALinkAtItsSeatsAndReopensItWhenSomeoneLeaves() {
        allowance = plus(3);
        IssuedShareLink one = create.create(OWNER, meeting.id(), options(null, 1, false, null));
        accept.accept(FRIEND, one.token());

        assertThatThrownBy(() -> accept.accept(SECOND, one.token())).isInstanceOf(ShareSeatsFullException.class);
        ShareLinkPreview full = preview.preview(SECOND, one.token());
        assertThat(full.seatsLeft()).isZero();
        assertThat(full.limitedByLink()).isTrue();
        assertThat(links.liveLinksOf(meeting.id(), NOW).getFirst().joined()).isEqualTo(1);

        members.remove(meeting.id(), FRIEND);
        assertThat(accept.accept(SECOND, one.token()).joined()).isTrue();
    }

    /**
     * 링크의 가릴 칸은 들어올 때 옮겨 적힌다. 링크를 고치면 그 뒤에 들어오는 사람에게만 가고, 먼저 들어온 사람의 가림은 그대로다.
     * 미리보기도 가린 칸을 싣지 않는다.
     */
    @Test
    void copiesTheHiddenFieldsAtJoinSoALaterEditOnlyReachesNewcomers() {
        allowance = plus(3);
        IssuedShareLink issued =
                create.create(OWNER, meeting.id(), options(ScheduleRole.CHECKER, null, false, HiddenField.MEMO));

        assertThat(preview.preview(FRIEND, issued.token()).schedule().description())
                .isNull();
        accept.accept(FRIEND, issued.token());
        editLink.edit(OWNER, meeting.id(), issued.link().id(), new ShareLinkChange(null, "가족", HiddenFields.none()));
        accept.accept(SECOND, issued.token());

        ScheduleMember friend = members.find(meeting.id(), FRIEND).orElseThrow();
        assertThat(friend.role()).isEqualTo(ScheduleRole.CHECKER);
        assertThat(friend.hidden().hides(HiddenField.MEMO)).isTrue();
        assertThat(friend.sees(meeting).description()).isNull();
        assertThat(members.find(meeting.id(), SECOND).orElseThrow().hidden().isEmpty())
                .isTrue();
        assertThat(links.liveLinksOf(meeting.id(), NOW).getFirst().link().label())
                .isEqualTo("가족");
    }

    /** 사람 줄은 들어온 링크의 이름을 소유자에게만 보인다. 꺼진 링크도 지워지기 전까지는 이름이 남는다. */
    @Test
    void namesTheLinkEachPersonCameThroughForTheOwnerUntilTheLinkIsDeleted() {
        allowance = plus(3);
        IssuedShareLink issued =
                create.create(OWNER, meeting.id(), new ShareLinkOptions(null, null, false, null, " 하객 단톡 ", null));
        accept.accept(FRIEND, issued.token());
        revoke.revoke(OWNER, meeting.id(), issued.link().id());

        assertThat(sharing.get(OWNER, meeting.id()).people().get(1).joinedViaLabel())
                .isEqualTo("하객 단톡");
        assertThat(sharing.get(FRIEND, meeting.id()).people().get(1).joinedViaLabel())
                .isNull();

        links.forget(issued.link().id());
        assertThat(sharing.get(OWNER, meeting.id()).people().get(1).joinedViaLabel())
                .isNull();
    }

    /** 끄기 전까지 켜 두는 링크는 끝 시각이 없고 한참 뒤에도 들어올 수 있다. 기간과 함께 고를 수는 없다. */
    @Test
    void keepsALinkWithoutAnEndOpenUntilItIsRevoked() {
        allowance = plus(3);
        IssuedShareLink forever = create.create(OWNER, meeting.id(), options(null, null, true, null));

        clock.advance(Duration.ofDays(1000));

        assertThat(forever.link().expiresAt()).isNull();
        assertThat(accept.accept(FRIEND, forever.token()).joined()).isTrue();
        assertThatThrownBy(() ->
                        create.create(OWNER, meeting.id(), new ShareLinkOptions(null, HOUR, true, null, null, null)))
                .isInstanceOfSatisfying(InvalidShareLinkException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidShareLinkException.Reason.DURATION_WITH_UNTIL_REVOKED));
    }

    @Test
    void refusesALabelLongerThanThirtyCharacters() {
        assertThat(ShareLink.normalizedLabel("   ")).isNull();
        assertThat(ShareLink.normalizedLabel("가".repeat(30))).hasSize(30);
        assertThatThrownBy(() -> ShareLink.normalizedLabel("가".repeat(31)))
                .isInstanceOf(InvalidShareLinkException.class);
    }

    private static void isOptionLimit(Throwable thrown) {
        assertThat(thrown).isInstanceOfSatisfying(PlanLimitExceededException.class, e -> assertThat(e.limit())
                .isEqualTo(PlanLimit.SHARE_OPTION_LIMIT));
    }

    /** 구독처럼 — 링크 5개, 체크만 가능·가림·무기한. */
    private static SharingAllowance plus(int seats) {
        return new SharingAllowance(
                10,
                seats,
                List.of(HOUR),
                5,
                List.of(ScheduleRole.VIEWER, ScheduleRole.EDITOR, ScheduleRole.CHECKER),
                true,
                true);
    }

    private static ShareLinkOptions options(
            ScheduleRole role, Integer seats, boolean untilRevoked, HiddenField hidden) {
        return new ShareLinkOptions(
                role,
                null,
                untilRevoked,
                seats,
                null,
                hidden == null ? HiddenFields.none() : HiddenFields.of(List.of(hidden)));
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
