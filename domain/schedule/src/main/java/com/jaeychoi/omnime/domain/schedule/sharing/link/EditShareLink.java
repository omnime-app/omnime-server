package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

import lombok.RequiredArgsConstructor;

/**
 * 켜진 링크를 고친다 — 내어 주는 자리·보낸 곳의 이름·가릴 칸·인원·기간. 소유자만. <b>주소·QR은 그대로</b>라 이미 보낸 QR을
 * 다시 보낼 필요가 없고, 바뀐 자리와 가릴 칸은 <b>이제부터 들어오는 사람에게만</b> 간다 — 이미 들어온 사람의 자리는 사람마다
 * 따로 바꾸고, 그 사람이 들어올 때 받은 가림은 그대로다.
 *
 * <p>공유 버튼은 링크를 기본값(보기만·첫 기간·남은 자리 전부)으로 곧바로 만든다. 그래서 만들 때 고르는 것은 전부 여기서 고친다
 * (2026-09-26 결정). 기간을 고치면 <b>지금부터 다시 센다</b>. 인원은 이 링크로 이미 들어와 함께하는 사람보다 적게 못 한다 —
 * 줄인다고 이미 들어온 사람을 빼지 않는다.
 */
@RequiredArgsConstructor
public class EditShareLink {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final SharingAllowances allowances;
    private final Clock clock;

    /**
     * @throws ShareLinkNotFoundException 이 일정의 링크가 아니다
     * @throws ShareLinkGoneException 꺼졌거나 끝난 링크다 — 바꿀 까닭이 없다
     * @throws InvalidShareLinkException 이름이 너무 길다, 인원이 이 링크로 들어온 사람보다 적거나 남은 자리를 넘는다, 인원과
     *     "제한 없음"을 함께 줬다, 기간과 "끄기 전까지"를 함께 줬다(400)
     * @throws ShareLinkDurationNotAllowedException 고를 수 없는 기간(400)
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 요금제가 허락하지 않는 자리·가림·끄기 전까지다(402)
     */
    public IssuedShareLink edit(UUID userId, UUID scheduleId, UUID linkId, ShareLinkChange change) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        if (change.role() == ScheduleRole.OWNER) {
            throw new IllegalArgumentException("a link cannot hand out the owner's place");
        }
        SharingAllowance allowance = allowances.of(granted.ownerId());
        if (change.role() != null) {
            allowance.requireRole(change.role());
        }
        if (change.hidden() != null) {
            allowance.requireHidden(change.hidden());
        }
        if (change.seats() != null && change.allSeats()) {
            throw new InvalidShareLinkException(InvalidShareLinkException.Reason.SEATS_OUT_OF_RANGE);
        }
        if (change.untilRevoked()) {
            if (change.duration() != null) {
                throw new InvalidShareLinkException(InvalidShareLinkException.Reason.DURATION_WITH_UNTIL_REVOKED);
            }
            allowance.requireUntilRevoked();
        } else if (change.duration() != null && !allowance.shareDurations().contains(change.duration())) {
            throw new ShareLinkDurationNotAllowedException(change.duration());
        }
        String label = change.label() == null ? null : ShareLink.normalizedLabel(change.label());
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    ShareLink link = locked.link(linkId)
                            .orElseThrow(ShareLinkNotFoundException::new)
                            .requireLive(now);
                    ScheduleRole role = change.role() == null ? link.role() : change.role();
                    String nextLabel = change.label() == null ? link.label() : label;
                    HiddenFields hidden = change.hidden() == null ? link.hidden() : change.hidden();
                    Integer seats =
                            change.allSeats() ? null : change.seats() == null ? link.maxJoins() : change.seats();
                    if (change.seats() != null) {
                        int joined = locked.joinedVia(linkId);
                        int most = joined + allowance.membersPerSchedule() - locked.memberCount();
                        if (seats < Math.max(1, joined) || seats > most) {
                            throw new InvalidShareLinkException(InvalidShareLinkException.Reason.SEATS_OUT_OF_RANGE);
                        }
                    }
                    Instant expiresAt = change.untilRevoked()
                            ? null
                            : change.duration() == null ? link.expiresAt() : now.plus(change.duration());
                    locked.changeLink(linkId, role, nextLabel, hidden, seats, expiresAt);
                    return locked.liveLinks(now).stream()
                            .filter(issued -> issued.link().id().equals(linkId))
                            .findFirst()
                            .orElseThrow(ShareLinkNotFoundException::new);
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /** 자리만 바꾼다(옛 앱). */
    public IssuedShareLink changeRole(UUID userId, UUID scheduleId, UUID linkId, ScheduleRole role) {
        return edit(userId, scheduleId, linkId, ShareLinkChange.role(role));
    }
}
