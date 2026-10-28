package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

/**
 * 링크를 연 사람에게 무슨 일정인지 보여 준다. 로그인한 사람만 — Omnime 사용자만 공유받는다. 아무것도 바꾸지 않는다.
 *
 * <p>일정이 지워졌으면 들어갈 일정이 없어 404다(링크 줄은 남아 되살리면 다시 열린다). 꺼졌거나 끝났으면 410이다.
 *
 * <p>이 링크가 가리는 칸(메모·장소)은 미리보기에서도 가린다 — 들어오기 전에 보이면 가린 뜻이 없다.
 */
public class PreviewShareLink {

    private final ShareLinks links;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final SharingAllowances allowances;
    private final BlockedPeople blocked;
    private final Clock clock;

    public PreviewShareLink(
            ShareLinks links,
            ScheduleRepository schedules,
            ScheduleMembers members,
            SharingAllowances allowances,
            Clock clock) {
        this(links, schedules, members, allowances, BlockedPeople.NONE, clock);
    }

    /**
     * 일정 주인과 차단 관계인 사람에게는 지운 일정의 링크와 같은 404다(L4 — 상대가 예전에 받은 내 링크). 이미 함께하는 사람이면(차단할 때
     * 그대로 두기로 했다) 그대로 보인다.
     */
    public PreviewShareLink(
            ShareLinks links,
            ScheduleRepository schedules,
            ScheduleMembers members,
            SharingAllowances allowances,
            BlockedPeople blocked,
            Clock clock) {
        this.links = links;
        this.schedules = schedules;
        this.members = members;
        this.allowances = allowances;
        this.blocked = blocked;
        this.clock = clock;
    }

    public ShareLinkPreview preview(UUID userId, String token) {
        ShareLink link = links.findByTokenHash(ShareLinkTokens.hash(token))
                .orElseThrow(ShareLinkNotFoundException::new)
                .requireLive(clock.instant());
        Schedule schedule = schedules
                .findByIdAndUserId(link.scheduleId(), link.createdBy())
                .orElseThrow(ShareLinkNotFoundException::new);
        UUID scheduleId = schedule.id();
        if (members.accessOf(scheduleId, userId).isEmpty() && blocked.between(userId, schedule.userId())) {
            throw new ShareLinkNotFoundException();
        }
        return new ShareLinkPreview(
                link,
                link.hidden().applyTo(schedule),
                members.nicknamesOf(List.of(schedule.userId())).get(schedule.userId()),
                members.accessOf(scheduleId, userId).map(ScheduleAccess::role).orElse(null),
                members.countsOf(List.of(scheduleId)).getOrDefault(scheduleId, 0),
                allowances.of(schedule.userId()).membersPerSchedule(),
                link.maxJoins() == null ? 0 : links.joinedVia(link.id()));
    }
}
