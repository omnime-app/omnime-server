package com.jaeychoi.omnime.app.api.controller;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.AskedTeamSettingsResponse;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.MemberRef;
import com.jaeychoi.omnime.app.api.controller.ScheduleProposalResponse.TeamTagResponse;
import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

import lombok.RequiredArgsConstructor;

/**
 * AI 대화에서 모임을 골라 요청한 제안의 모임 꼬리표. 이 제안은 개인 목록·대화에 나오지만 받아들이면 모임 일정이 되므로, 앱이 모임
 * 제안 카드와 확인 시트로 그리게 꼬리표를 싣는다. 함께 보는 모임 제안(모임 연동)의 꼬리표는 그 목록이 따로 싣는다.
 *
 * <p>그사이 모임을 나갔거나 모임이 끝났으면 이름을 모른다 — 이름은 빈 글, 색은 비운다. 이름을 {@code null}로 두지 않는 것은 이름을
 * 꼭 있는 값으로 읽는 옛 앱(1.11.2 이하)이 목록 전체를 읽지 못하게 되기 때문이다. 받아들이면 모임 제안 경로가 404·410으로 막는다.
 */
@RequiredArgsConstructor
public final class AskedTeamTags {

    /** 모임을 모르는 조립(시험). 꼬리표는 id만 싣는다. */
    public static final AskedTeamTags NO_TEAMS = new AskedTeamTags(userId -> Map.of(), people -> Map.of());

    /** 내가 멤버인 진행 중인 모임의 꼬리표({@code TeamProposalDecisions#activeTeamsOf}). */
    private final Function<UUID, Map<UUID, TeamCard>> activeTeamsOf;

    /** 사람 id → 지금 별명. 고른 멤버를 카드에 이름으로 보인다. */
    private final Function<Collection<UUID>, Map<UUID, String>> namesOf;

    /** 제안 id → 꼬리표. 요청한 모임 제안만 키로 있다. 그런 제안이 없으면 모임을 읽지 않는다. */
    Map<UUID, TeamTagResponse> of(UUID userId, Collection<ScheduleProposal> proposals) {
        if (proposals.stream().noneMatch(proposal -> proposal.team().asked())) {
            return Map.of();
        }
        Map<UUID, TeamCard> teams = activeTeamsOf.apply(userId);
        Map<UUID, String> names = namesOf.apply(proposals.stream()
                .filter(proposal -> proposal.team().asked() && proposal.team().settings() != null)
                .flatMap(proposal -> proposal.team().settings().memberIds().stream())
                .collect(Collectors.toSet()));
        return proposals.stream()
                .filter(proposal -> proposal.team().asked())
                .collect(Collectors.toMap(
                        ScheduleProposal::id,
                        proposal -> tagOf(
                                proposal.team().teamId(),
                                teams.get(proposal.team().teamId()),
                                settingsOf(proposal.team().settings(), names)),
                        (left, right) -> left));
    }

    /**
     * 대기 중인데 그 모임에서 더는 만들 수 없는 제안 — 모임을 나갔거나 내보내졌거나 모임이 끝났다(설계 5, Q6: 대화와 목록에서 사라진다).
     * 줄은 지우지 않는다. 받아들인·버린 제안은 기록이라 그대로 보인다.
     */
    Set<UUID> recalled(UUID userId, Collection<ScheduleProposal> proposals) {
        List<ScheduleProposal> waiting = proposals.stream()
                .filter(proposal -> proposal.team().asked() && proposal.status() == ProposalStatus.PENDING)
                .toList();
        if (waiting.isEmpty()) {
            return Set.of();
        }
        Map<UUID, TeamCard> teams = activeTeamsOf.apply(userId);
        return waiting.stream()
                .filter(proposal -> !teams.containsKey(proposal.team().teamId()))
                .map(ScheduleProposal::id)
                .collect(Collectors.toSet());
    }

    private static TeamTagResponse tagOf(UUID teamId, TeamCard card, AskedTeamSettingsResponse settings) {
        return card == null
                ? new TeamTagResponse(teamId, "", null, settings)
                : new TeamTagResponse(card.teamId(), card.name(), card.color(), settings);
    }

    private static AskedTeamSettingsResponse settingsOf(AskedTeamSettings settings, Map<UUID, String> names) {
        if (settings == null) {
            return null;
        }
        return new AskedTeamSettingsResponse(
                settings.categoryType(),
                settings.everyone() ? "ALL" : "SELECTED",
                settings.memberIds().stream()
                        .map(id -> new MemberRef(id, names.getOrDefault(id, "")))
                        .toList(),
                settings.unmatchedNames(),
                settings.applyOpen(),
                settings.participantsCanEdit(),
                settings.sendable());
    }
}
