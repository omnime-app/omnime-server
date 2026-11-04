package com.jaeychoi.omnime.domain.roster.view;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate.PublishedView;

import lombok.RequiredArgsConstructor;

/**
 * 게시된 근무표 보기 — 전체 표, 오늘 근무, 내 근무 요약(화면 6절). 모임장과 그 근무표의 근무할 멤버만 본다({@link
 * RosterGate#readablePublished}). 다듬기 중인 다음 revision은 여기서 보이지 않는다.
 */
@RequiredArgsConstructor
public class ViewPublishedRoster {

    private final RosterGate gate;
    private final CheckRoster check;
    private final Clock clock;

    /** 게시된 revision의 전체 표와 보는 자리. 근무표에서 빠진 멤버의 칸은 뺀다. */
    public PublishedView table(UUID userId, UUID rosterId) {
        PublishedView view = gate.readablePublished(userId, rosterId);
        RosterSnapshot published = view.snapshot();
        PublishedShifts shifts = PublishedShifts.of(published);
        return new PublishedView(
                new RosterSnapshot(published.roster(), published.members(), published.dayDemands(), shifts.cells()),
                view.team(),
                view.owner(),
                view.member());
    }

    /** @param date 볼 날. 비면 근무하는 곳의 오늘 */
    public PublishedDay day(UUID userId, UUID rosterId, LocalDate date) {
        PublishedView view = gate.readablePublished(userId, rosterId);
        PublishedShifts shifts = PublishedShifts.of(view.snapshot());
        return new PublishedDay(shifts.on(date != null ? date : shifts.today(clock.instant())), view.owner());
    }

    /**
     * 게시된 revision으로 센 내 근무와 신청 반영 — 들어주지 못한 신청마다 그날의 사정을 싣는다.
     *
     * @throws RosterNotFoundException 근무할 멤버가 아니다(모임장이어도 근무하지 않으면 내 근무가 없다)
     */
    public MyRosterSummary mine(UUID userId, UUID rosterId) {
        PublishedView view = gate.readablePublished(userId, rosterId);
        if (!view.member()) {
            throw new RosterNotFoundException(rosterId);
        }
        UUID memberId = view.snapshot().memberOf(userId).orElseThrow().memberId();
        MemberTally tally = check.tallyOf(view.snapshot(), memberId);
        return PublishedShifts.of(view.snapshot())
                .summaryOf(memberId)
                .withRequests(tally.requestsMet(), tally.requestsTotal(), tally.unmet());
    }
}
