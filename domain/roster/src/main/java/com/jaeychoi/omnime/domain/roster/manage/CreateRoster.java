package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotesLimit;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplateNotFoundException;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 근무표를 만든다(모임장만, Q1). 고른 근무 규칙을 <b>복사해</b> 들고, 만드는 중(DRAFT)에서 시작한다. 직접 배정은 {@link
 * StartRosterEditing}으로 다듬기에 들어간다.
 *
 * <p>근무할 멤버는 상한(S7)을 여기서 막는다 — 근무표당 사람 수와 사람 × 날 수. 임시 멤버(임시 멤버 서버 2)도 함께 센다. 짝은 근무 규칙의
 * 짝 중 둘 다 근무할 멤버인 것과 요청의 임시 멤버가 든 짝이다(합쳐 짝 상한 안).
 */
@RequiredArgsConstructor
public class CreateRoster {

    private final Rosters rosters;
    private final RosterTemplates templates;
    private final RosterTeams teams;
    private final RosterLimits limits;
    private final RosterNotesLimit notesLimit;
    private final Clock clock;

    /**
     * @throws RosterTemplateNotFoundException 그 모임에 그런 근무 규칙이 없다
     * @throws com.jaeychoi.omnime.domain.roster.InvalidRosterException 신청 받기인데 시간대가 없거나 마감이 범위 밖이다
     */
    public Roster create(UUID userId, UUID teamId, NewRoster input) {
        RosterSnapshot built = build(userId, teamId, input);
        rosters.insert(built.roster(), built.members(), built.dayDemands());
        return built.roster();
    }

    /**
     * 만들기 전에 본다 — 만들기와 같은 검사(모임장·근무 규칙·기간·마감·멤버·특정 날 인원)를 지난 근무표를 저장하지 않고 돌려준다. Omni의 근무표
     * 만들기 확인 카드가 이것으로 사전 점검을 미리 센다({@link CheckRoster#precheckOf}).
     */
    public RosterSnapshot preview(UUID userId, UUID teamId, NewRoster input) {
        return build(userId, teamId, input);
    }

    private RosterSnapshot build(UUID userId, UUID teamId, NewRoster input) {
        RosterTeam team = teams.requireActiveOwner(userId, teamId);
        RosterTemplate template = templates
                .find(teamId, input.templateId())
                .orElseThrow(() -> new RosterTemplateNotFoundException(input.templateId()));
        Instant now = clock.instant();
        Roster roster = Roster.create(
                teamId,
                userId,
                input.title(),
                input.startDate(),
                input.endDate(),
                input.mode(),
                input.requestDeadline(),
                template.body(),
                template.id(),
                limits,
                RosterDetails.validated(
                        input.location(), input.notes(), input.reminderMinutesBefore(), notesLimit.maxNotesFor(userId)),
                Roster.zoneOf(input.timezone()),
                now);
        RosterInputs inputs = new RosterInputs(roster, limits);
        RosterInputs.requireDistinct(
                input.members().stream().map(MemberInput::userId).toList());
        inputs.requireWithinLimits(input.members().size() + input.guests().size());
        List<RosterMember> members = new ArrayList<>();
        input.members().forEach(member -> members.add(inputs.member(team, member, MemberJoin.START, null)));
        input.guests().forEach(guest -> members.add(inputs.guest(guest, MemberJoin.START, null, members)));
        List<DayDemand> dayDemands = inputs.dayDemands(input.dayDemands());
        // 근무 규칙의 짝(회원 번호)을 이 근무표의 근무 멤버 번호로 — 둘 다 근무할 멤버인 짝만 담는다. 임시 멤버가 든 짝은 그 뒤에 붙는다.
        List<Pair> pairs = new ArrayList<>(Pair.toMembers(template.body().pairs(), members));
        input.guestPairs().forEach(pair -> pairs.add(RosterInputs.guestPair(pair, members)));
        Roster paired = roster.withRules(roster.rules().withPairs(pairs));
        return new RosterSnapshot(paired, members, dayDemands, List.of());
    }
}
