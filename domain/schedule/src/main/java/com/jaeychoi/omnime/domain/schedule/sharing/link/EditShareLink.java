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
 * 켜진 링크를 고친다 — 내어 주는 자리·보낸 곳의 이름·가릴 칸. 소유자만. <b>주소·QR은 그대로</b>라 이미 보낸 QR을 다시 보낼
 * 필요가 없고, 바뀐 자리와 가릴 칸은 <b>이제부터 들어오는 사람에게만</b> 간다 — 이미 들어온 사람의 자리는 사람마다 따로 바꾸고,
 * 그 사람이 들어올 때 받은 가림은 그대로다.
 *
 * <p>기간은 고치지 않는다. 이미 보낸 "4:25까지"라는 약속이라, 다른 기간은 새 링크로 만든다.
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
     * @throws InvalidShareLinkException 이름이 너무 길다(400)
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 요금제가 허락하지 않는 자리·가림이다(402)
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
        String label = change.label() == null ? null : ShareLink.normalizedLabel(change.label());
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    ShareLink link = locked.link(linkId)
                            .orElseThrow(ShareLinkNotFoundException::new)
                            .requireLive(now);
                    ScheduleRole role = change.role() == null ? link.role() : change.role();
                    String nextLabel = change.label() == null ? link.label() : label;
                    HiddenFields hidden = change.hidden() == null ? link.hidden() : change.hidden();
                    locked.changeLink(linkId, role, nextLabel, hidden);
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
