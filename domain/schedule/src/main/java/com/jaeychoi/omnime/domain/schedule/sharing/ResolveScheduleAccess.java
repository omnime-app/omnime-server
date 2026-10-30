package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

/**
 * 이 사람이 이 일정에 어떤 자리로 닿는지. 소유자도 멤버도 아니면 지금처럼 404다 — 남의 일정이 있다는 사실을 감춘다.
 *
 * <p><b>모임 일정이면 한 단계 더 본다</b>(설계 3절). 소유자·멤버는 지금처럼이고, 그 밖의 사람은 응답 줄·모임 자리·신청 받기로
 * {@link MyPlace}를 정해 보이는 자리면 {@link ScheduleRole#VIEWER}를 준다 — 멤버 줄이 없으니 캘린더 목록에는 들지 않는다.
 * 보이지 않는 자리와 모임 밖 사람은 404다. 삭제 대기 모임의 일정({@code team_hidden_at})은 모두에게 404이고, 끝난 모임의 일정은
 * 자리를 그대로 주되 보기만이다({@link ScheduleAccess#readOnly()}).
 *
 * <p><b>참여자 편집이 꺼진 모임 일정이면 참여자는 체크만 한다</b>(2026-10-09 결정, {@link ScheduleTeam#participantRole}) — 완료·하위
 * 작업 체크와 자기 알림은 되고 내용은 못 고친다. 멤버 줄은 편집 그대로 두고 여기서 깎는다. 주인은 설정과 상관없이 주인이다.
 *
 * <p><b>차단 관계인 사람이 만든 모임 일정은 참석자가 아니면 보이지 않는다</b>(기획 2026-10-08 S1′·S2′·N3) — 요청받음·신청 가능 같은 자리로도
 * 열리지 않고 지운 일정처럼 404다. 차단할 때 그대로 두기로 한 일정은 참석자로 남아 있으니 그대로 보인다(S3처럼 이름만 빠진다).
 *
 * <p><b>근무표가 만든 근무도 보기만이다</b>({@link ScheduleTeam#isShift}) — 근무는 근무표에서만 바뀐다. 끝난 모임과 같은 자리라 내용
 * 고치기·지우기·공유는 403 {@code SCHEDULE_READ_ONLY}이고 자기 알림만 바꾼다.
 *
 * <p><b>사용자 경로(앱의 요청)만 여기를 지난다.</b> AI가 일정을 바꾸는 길은 소유자의 것만 고르므로(2026-09-25 결정)
 * 기존 유스케이스를 제 사용자 id로 그대로 부른다.
 */
public class ResolveScheduleAccess {

    private final ScheduleMembers members;
    private final TeamScheduleRecords teamRecords;
    private final TeamDirectory teams;
    private final BlockedPeople blocked;

    public ResolveScheduleAccess(ScheduleMembers members, TeamScheduleRecords teamRecords, TeamDirectory teams) {
        this(members, teamRecords, teams, BlockedPeople.NONE);
    }

    public ResolveScheduleAccess(
            ScheduleMembers members, TeamScheduleRecords teamRecords, TeamDirectory teams, BlockedPeople blocked) {
        this.members = members;
        this.teamRecords = teamRecords;
        this.teams = teams;
        this.blocked = blocked;
    }

    /** 모임 일정이 없는 자리(시험, 공유만 보는 조립). */
    public ResolveScheduleAccess(ScheduleMembers members) {
        this(members, TeamScheduleRecords.NONE, TeamDirectory.NONE);
    }

    public ScheduleAccess of(UUID userId, UUID scheduleId) {
        Optional<ScheduleAccess> granted = members.accessOf(scheduleId, userId);
        Optional<ScheduleTeam> team = teamRecords.teamOf(scheduleId);
        if (team.isPresent()) {
            granted = inTeam(userId, team.get(), granted);
        }
        return granted.orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /** 멤버 줄을 이 판단이 주는 자리로({@link TeamScheduleRecords#grantedRoles}). 멤버 줄을 바로 읽는 자리가 쓴다. */
    public List<ScheduleMember> grantedRoles(List<ScheduleMember> joined) {
        return teamRecords.grantedRoles(joined);
    }

    private Optional<ScheduleAccess> inTeam(UUID userId, ScheduleTeam team, Optional<ScheduleAccess> granted) {
        if (team.isHidden()) {
            return Optional.empty();
        }
        Optional<TeamLifecycle> status = teams.statusOf(team.teamId());
        if (status.isEmpty() || status.get() == TeamLifecycle.PENDING_DELETE) {
            return Optional.empty();
        }
        boolean owner = granted.map(ScheduleAccess::isOwner).orElse(false);
        boolean member = granted.isPresent() && !owner;
        if (!owner && !member && blocked.between(userId, team.ownerId())) {
            return Optional.empty();
        }
        List<TeamScheduleRequest> requests =
                owner || member ? List.of() : teamRecords.requestsOf(team.scheduleId(), userId);
        Optional<MyPlace> place = MyPlace.decide(
                owner,
                member,
                owner || member ? Optional.empty() : teams.roleOf(team.teamId(), userId),
                team.acceptsApplications(),
                requests,
                team.categoryType().includesWholeTeam());
        if (place.isEmpty()) {
            return Optional.empty();
        }
        ScheduleRole role = granted.map(ScheduleAccess::role)
                .map(stored -> owner ? stored : team.participantRole(stored))
                .orElse(ScheduleRole.VIEWER);
        boolean archived = status.get() == TeamLifecycle.ARCHIVED;
        return Optional.of(new ScheduleAccess(
                team.scheduleId(),
                team.ownerId(),
                role,
                archived || team.isShift(),
                place,
                team.isShift() && !archived));
    }
}
