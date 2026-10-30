package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterNotesLimit;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 근무표의 이름·장소·메모·미리 알림을 바꾼다(모임장만, 지우지 않은 근무표면 어느 상태든). 이미 만든 근무 일정에는 <b>다음 게시</b>가 앞으로
 * 근무에 옮긴다 — 게시 뒤 편집과 같은 길이다(바뀐 알림을 보내지 않는다).
 *
 * <p>비운 칸({@code null})은 그대로 둔다. 장소·메모를 지우려면 빈 글을, 미리 알림을 모두 끄려면 빈 목록을 보낸다.
 */
@RequiredArgsConstructor
public class UpdateRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterNotesLimit notesLimit;
    private final Clock clock;

    public record Changes(String title, String location, String notes, List<Integer> reminderMinutesBefore) {}

    /** @throws com.jaeychoi.omnime.domain.roster.InvalidRosterException 이름이 비었거나 길거나, 장소·메모가 길거나, 미리 알림이 범위 밖이다 */
    public Roster update(UUID userId, UUID rosterId, Changes changes) {
        gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    Roster roster = locked.snapshot().roster();
                    RosterDetails before = roster.details();
                    String title = changes.title() == null ? roster.title() : Roster.titleOf(changes.title());
                    RosterDetails details = RosterDetails.validated(
                            changes.location() == null ? before.location() : changes.location(),
                            changes.notes() == null ? before.notes() : changes.notes(),
                            changes.reminderMinutesBefore() == null
                                    ? before.reminderMinutesBefore()
                                    : changes.reminderMinutesBefore(),
                            notesLimit.maxNotesFor(userId));
                    Roster updated = roster.withTitleAndDetails(title, details, clock.instant());
                    locked.updateTitleAndDetails(title, details, updated.updatedAt());
                    return updated;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
