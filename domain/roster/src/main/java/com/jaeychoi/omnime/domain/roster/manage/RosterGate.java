package com.jaeychoi.omnime.domain.roster.manage;

import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 근무표에 들어가는 문 — 근무표를 찾고 그 모임에서 이 사람의 자리를 본다(화면 6-1).
 *
 * <ul>
 *   <li>다듬기·규칙·경고(게시 전 근무표 전부) — 모임장만({@link #readable}·{@link #writable}).
 *   <li>게시된 근무표(전체 표·오늘 근무·내 근무) — 모임장과 <b>그 근무표의 근무할 멤버</b>만({@link #readablePublished}). 근무하지 않는
 *       모임 멤버에게는 근무표가 없는 것과 같다(404). 근무표에서 빠지면 그 순간부터 못 본다.
 *   <li>게시된 근무표에 멤버가 쓰기(근무 바꾸기 요청·모임장에게 알리기) — 보기와 같은 자리이고 모임이 진행 중일 때만({@link
 *       #writablePublished}). 끝난 모임은 보기만 한다(410 {@code TEAM_ENDED}, 모임장 쓰기와 같다).
 * </ul>
 *
 * <p><b>쓰기는 잠근 뒤 문을 한 번 더 지난다.</b> 잠그기 전에 본 모임장·모임 상태는 잠그는 사이에 바뀔 수 있다(모임장 넘기기·모임 끝내기) — 쓰는
 * 쪽이 {@link Rosters#locked} 안에서 {@link #writable}(또는 {@link RosterTeams#requireActiveMember})을 다시 부른다. 잠그기 전의 문은
 * 막힐 사람이 근무표 행을 잡지 않게 하는 빠른 거절이다.
 */
@RequiredArgsConstructor
public class RosterGate {

    private final Rosters rosters;
    private final RosterTeams teams;

    /** @throws RosterNotFoundException 없거나 지웠다 */
    public Roster readable(UUID userId, UUID rosterId) {
        Roster roster = find(rosterId);
        teams.requireOwner(userId, roster.teamId());
        return roster;
    }

    /**
     * 게시된 근무표 보기 — 모임장이거나 근무할 멤버. 게시 전이면 모임장에게는 409, 멤버에게는 없는 것과 같다.
     *
     * @throws RosterNotFoundException 없거나 지웠거나, 이 사람이 근무할 멤버가 아니거나, 멤버에게 아직 게시 전이다
     * @throws RosterStateException 모임장에게 아직 게시 전이다
     */
    public PublishedView readablePublished(UUID userId, UUID rosterId) {
        Roster roster = find(rosterId);
        RosterTeam team = teams.requireMember(userId, roster.teamId());
        RosterSnapshot snapshot =
                rosters.publishedSnapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
        boolean owner = team.isOwner(userId);
        boolean member =
                snapshot.members().stream().anyMatch(row -> row.userId().equals(userId) && !row.left());
        if (!owner && !member) {
            throw new RosterNotFoundException(rosterId);
        }
        if (!roster.isPublished()) {
            if (!owner) {
                throw new RosterNotFoundException(rosterId);
            }
            throw new RosterStateException(rosterId, roster.status(), RosterStateException.Reason.NOT_PUBLISHED);
        }
        return new PublishedView(snapshot, team, owner, member);
    }

    /**
     * 게시된 근무표를 보는 자리.
     *
     * @param snapshot 게시된 revision의 근무표
     * @param member 이 사람이 근무할 멤버인가(모임장도 근무하면 참)
     */
    public record PublishedView(RosterSnapshot snapshot, RosterTeam team, boolean owner, boolean member) {}

    /**
     * 게시된 근무표에 멤버가 쓴다 — {@link #readablePublished}와 같은 자리이고 모임이 진행 중일 때만. 끝난 모임이면 410이다(보이지 않는 사람은 그 전에
     * 404).
     */
    public PublishedView writablePublished(UUID userId, UUID rosterId) {
        PublishedView view = readablePublished(userId, rosterId);
        RosterTeam team =
                teams.requireActiveMember(userId, view.snapshot().roster().teamId());
        return new PublishedView(view.snapshot(), team, view.owner(), view.member());
    }

    /** 잠근 뒤 멤버의 쓰기를 다시 본다 — 진행 중인 모임의 멤버(모임장 포함). 지금 모임 멤버를 함께 준다. */
    public RosterTeam activeMember(UUID userId, UUID teamId) {
        return teams.requireActiveMember(userId, teamId);
    }

    /** 바꾸기 — 진행 중인 모임의 모임장만. 지금 모임 멤버를 함께 준다. 잠근 뒤에 다시 부른다(위). */
    public RosterTeam writable(UUID userId, UUID rosterId) {
        Roster roster = find(rosterId);
        return teams.requireActiveOwner(userId, roster.teamId());
    }

    private Roster find(UUID rosterId) {
        return rosters.find(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
