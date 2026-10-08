package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 링크로 일정에 들어온다.
 *
 * <p><b>동시에 들어올 때.</b> 일정 행을 잠근 뒤에 링크 상태를 다시 읽고 자리를 센다. 자리 하나에 두 사람이 오면 먼저 잠근
 * 사람만 들어오고, 뒤 사람은 기다렸다가 새로 세어 409를 받는다. 같은 사람이 두 기기로 누르면 두 번째는 "이미 멤버"를 본다.
 * 참여 순간 소유자가 링크를 끄면 끄기도 같은 행을 잠그므로 먼저 커밋한 쪽이 이긴다.
 *
 * <p>자리 수는 늘 <b>소유자의</b> 요금제로 잰다. 링크에 인원이 있으면 그것도 본다 — 일정 한도와 "이 링크로 들어와 지금
 * 함께하는 사람 수 &lt; 링크 인원" 둘 다 맞아야 들어온다. 둘 중 하나라도 차면 같은 409다.
 *
 * <p>링크의 가릴 칸은 이때 멤버에게 옮겨 적는다. 소유자가 나중에 링크를 고치거나 지워도 이 사람에게 가린 것은 그대로다.
 */
public class AcceptShareLink {

    private final ShareLinks links;
    private final SharingAllowances allowances;
    private final BlockedPeople blocked;
    private final Clock clock;

    public AcceptShareLink(ShareLinks links, SharingAllowances allowances, Clock clock) {
        this(links, allowances, BlockedPeople.NONE, clock);
    }

    /** 일정 주인과 차단 관계인 사람에게 링크는 지운 일정의 링크와 같다(L4) — 이미 함께하는 사람이면 그대로다. */
    public AcceptShareLink(ShareLinks links, SharingAllowances allowances, BlockedPeople blocked, Clock clock) {
        this.links = links;
        this.allowances = allowances;
        this.blocked = blocked;
        this.clock = clock;
    }

    /**
     * @throws ShareLinkNotFoundException 그런 링크가 없다(일정이 지워졌을 때도)
     * @throws ShareLinkGoneException 꺼졌거나 끝났다
     * @throws ShareSeatsFullException 자리가 다 찼다
     */
    public AcceptedShareLink accept(UUID userId, String token) {
        ShareLink found =
                links.findByTokenHash(ShareLinkTokens.hash(token)).orElseThrow(ShareLinkNotFoundException::new);
        Instant now = clock.instant();
        return links.locked(found.scheduleId(), locked -> {
                    ShareLink link = locked.link(found.id())
                            .orElseThrow(ShareLinkNotFoundException::new)
                            .requireLive(now);
                    if (locked.ownerId().equals(userId)) {
                        return new AcceptedShareLink(locked.scheduleId(), false, ScheduleRole.OWNER);
                    }
                    Optional<ScheduleRole> already = locked.memberRoleOf(userId);
                    if (already.isPresent()) {
                        return new AcceptedShareLink(locked.scheduleId(), false, already.get());
                    }
                    if (blocked.between(userId, locked.ownerId())) {
                        throw new ShareLinkNotFoundException();
                    }
                    int seats = allowances.of(locked.ownerId()).membersPerSchedule();
                    if (locked.memberCount() >= seats) {
                        throw new ShareSeatsFullException(locked.scheduleId(), seats);
                    }
                    if (link.maxJoins() != null && locked.joinedVia(link.id()) >= link.maxJoins()) {
                        throw new ShareSeatsFullException(locked.scheduleId(), link.maxJoins());
                    }
                    locked.addMember(userId, link.role(), link.id(), link.hidden(), now);
                    return new AcceptedShareLink(locked.scheduleId(), true, link.role());
                })
                .orElseThrow(ShareLinkNotFoundException::new);
    }
}
