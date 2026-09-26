package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 초대 링크를 만든다 — 공유 버튼({@link #share})과 설정의 새 링크({@link #create}). 소유자만 — 편집 가능한 사람도 사람을
 * 들이지는 못한다.
 *
 * <p>한도는 <b>잠근 뒤에</b> 센다. 같은 일정에서 두 기기가 동시에 링크를 만들거나, 두 일정에서 동시에 첫 링크를 만들어
 * 공유 중인 일정 수를 넘지 않게 — 일정 행 잠금과 소유자 단위 잠금이 둘을 줄 세운다.
 *
 * <p>"공유 중" = 함께하는 사람이 있거나 켜진 링크가 있다. 이미 공유 중인 일정에 링크를 하나 더 만드는 것은 공유 중인 일정
 * 수를 늘리지 않으므로 그 한도를 보지 않는다.
 */
@RequiredArgsConstructor
public class CreateShareLink {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final SharingAllowances allowances;
    private final Clock clock;

    /**
     * 공유 버튼. <b>켜진 링크가 있으면 그것을</b>(가장 최근 것), 없으면 기본값 — 보기만 가능 · 고를 수 있는 기간의 첫 값 — 으로
     * 만들어 돌려준다. 누를 때마다 새 링크가 생기면 먼저 보낸 QR이 헛것이 되고, 켜 둘 수 있는 링크가 1개면 두 번째부터 막힌다.
     *
     * @throws PlanLimitExceededException 공유 중인 일정 수가 다 찼다(402). 앱은 멈출 일정을 고르게 한다
     */
    public IssuedShareLink share(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        SharingAllowance allowance = allowances.of(granted.ownerId());
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    List<IssuedShareLink> live = locked.liveLinks(now);
                    if (!live.isEmpty()) {
                        return live.getLast();
                    }
                    return issue(locked, userId, ScheduleRole.VIEWER, allowance.defaultDuration(), allowance, now);
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /**
     * 설정에서 새 링크를 만든다.
     *
     * @param role 비어 있으면 보기만 가능 — 넓게 퍼질 수 있는 링크라 좁은 쪽이 기본이다
     * @param duration 비어 있으면 기본 기간(고를 수 있는 것 중 첫 값)
     * @throws ShareLinkDurationNotAllowedException 고를 수 없는 기간(400)
     * @throws PlanLimitExceededException 켜 둘 수 있는 링크 수나 공유 중인 일정 수를 넘는다(402)
     */
    public IssuedShareLink create(UUID userId, UUID scheduleId, ScheduleRole role, Duration duration) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        SharingAllowance allowance = allowances.of(granted.ownerId());
        Duration lifetime = duration == null ? allowance.defaultDuration() : duration;
        if (!allowance.shareDurations().contains(lifetime)) {
            throw new ShareLinkDurationNotAllowedException(lifetime);
        }
        ScheduleRole handedOut = role == null ? ScheduleRole.VIEWER : role;
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> issue(locked, userId, handedOut, lifetime, allowance, now))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    private static IssuedShareLink issue(
            LockedSharing locked,
            UUID userId,
            ScheduleRole role,
            Duration lifetime,
            SharingAllowance allowance,
            Instant now) {
        if (locked.readOnly()) {
            throw new ReadOnlyScheduleException(locked.scheduleId());
        }
        int liveLinks = locked.liveLinkCount(now);
        if (liveLinks >= allowance.activeSharePerSchedule()) {
            throw new PlanLimitExceededException(
                    PlanLimit.SHARE_LINK_LIMIT, "이 일정에는 링크를 " + allowance.activeSharePerSchedule() + "개까지 켜 둘 수 있어요.");
        }
        boolean alreadyShared = liveLinks > 0 || locked.memberCount() > 0;
        if (!alreadyShared && locked.sharedScheduleCountOfOwner(now) >= allowance.sharedSchedules()) {
            throw new PlanLimitExceededException(
                    PlanLimit.SHARED_SCHEDULE_LIMIT, "지금은 일정 " + allowance.sharedSchedules() + "개까지 공유할 수 있어요.");
        }
        String token = ShareLinkTokens.generate();
        ShareLink link =
                new ShareLink(UuidV7.generate(now), locked.scheduleId(), role, userId, now, now.plus(lifetime), null);
        locked.insertLink(link, token);
        return new IssuedShareLink(link, token);
    }
}
