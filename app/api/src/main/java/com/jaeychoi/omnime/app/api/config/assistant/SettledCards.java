package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.ref.RefAlias;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 더는 기다리지 않는 카드를 가리킨 도구에게 — 사람은 카드가 아니라 일정을 말한다. 넣은 새 일정 카드(p1)를 두고 "내일로 옮겨줘"·"지워줘"라고
 * 하면 모델이 그 카드를 고치거나 닫으려 하는데, 사람이 말한 것은 카드가 만든 일정이다(2026-10-28 실기기: "변경 제안을 만들지 못했어요. 카드가
 * 이미 처리됐거나…"). 그래서 실패만 돌려주지 않고 <b>까닭 코드와 그 일정</b>을 돌려준다 — 관문이 일정을 참조(s1)로 바꿔 내주므로 모델이
 * 같은 턴에 그 일정으로 {@code propose_update}·{@code propose_cancel}을 부른다. 판정은 여기 코드가 하고 지시문은 코드를 말로 옮기기만 한다.
 *
 * <ul>
 *   <li>넣은 새 일정 카드 → {@value #ALREADY_ADDED}와 만든 일정(일정의 {@code interpretationId}가 이 카드다). 사용자가 고쳐서 넣었어도 같다
 *   <li>반영한 바꾸기·하위 작업·코스 카드, 되돌린 취소 카드 → {@value #ON_THE_CALENDAR}와 그 대상 일정
 *   <li>반영한 취소 카드 → {@value #ALREADY_CANCELLED}(되살리기는 그 카드로 {@code propose_restore})
 *   <li>반영했는데 일정이 그 뒤 지워졌다(지움 표시도 지운 것이다)·지금은 볼 수 없다 → {@value #SCHEDULE_GONE}
 *   <li>무시한 카드 → {@value #DISMISSED}(달력에 아무것도 들어가지 않았다)
 *   <li>고쳐 말해 새 카드로 갈음된 카드 → 가장 새 카드를 따라간다. 새 카드가 기다리면 {@value #REVISED}와 그 카드
 * </ul>
 */
@RequiredArgsConstructor
public final class SettledCards {
    static final String ALREADY_ADDED = "ALREADY_ADDED_CHANGE_THE_SCHEDULE";
    static final String ON_THE_CALENDAR = "ON_THE_CALENDAR_CHANGE_THE_SCHEDULE";
    static final String ALREADY_CANCELLED = "ALREADY_CANCELLED";
    static final String SCHEDULE_GONE = "SCHEDULE_ALREADY_DELETED";
    static final String DISMISSED = "CARD_DISMISSED";
    static final String REVISED = "CARD_REVISED_USE_THE_NEWER";

    /** 고쳐 말한 사슬을 따라가는 상한. 사슬은 대화 한 번에 몇 번이고, 고리가 생겨도 멈춘다. */
    private static final int MAX_REVISIONS = 20;

    private final ScheduleProposalRepository proposals;
    private final ScheduleRepository schedules;
    private final ViewSchedule viewSchedule;
    private final UserTimezoneResolver timezones;

    /**
     * 카드가 더는 기다리지 않으면 까닭과 함께 돌려줄 것. 기다리는 카드이거나 이 사람의 카드가 아니면 비어 있다 — 부르는 도구가 제 길을 간다.
     *
     * @param noteKey 도구가 쓰는 덧말 이름({@code not_proposed}·{@code not_dismissed})
     */
    public Optional<ToolOutput> outcomeOf(ToolContext context, UUID proposalId, String noteKey) {
        UUID userId = context.principal().userId();
        Optional<ScheduleProposal> found = latestOf(userId, proposalId);
        if (found.isEmpty()
                || found.get().status() == ProposalStatus.PENDING
                        && found.get().id().equals(proposalId)) {
            return Optional.empty();
        }
        ScheduleProposal card = found.get();
        if (card.status() == ProposalStatus.PENDING) {
            return Optional.of(new ToolOutput(
                    List.of(ProposalDesk.entityOf(card, timezones.timezoneOf(userId))), Map.of(noteKey, REVISED)));
        }
        if (card.status() == ProposalStatus.REJECTED) {
            return Optional.of(ToolOutput.note(noteKey, DISMISSED));
        }
        if (card.status() == ProposalStatus.ACCEPTED && card.type() == ProposalType.CANCEL) {
            return Optional.of(ToolOutput.note(noteKey, ALREADY_CANCELLED));
        }
        ZoneId zone = timezones.timezoneOf(userId);
        List<ToolEntity> live = liveSchedulesOf(userId, card).stream()
                .map(viewed -> ScheduleFields.of(viewed.hidden().applyTo(viewed.schedule()), zone))
                .toList();
        if (live.isEmpty()) {
            return Optional.of(ToolOutput.note(noteKey, SCHEDULE_GONE));
        }
        String reason = card.type() == ProposalType.CREATE ? ALREADY_ADDED : ON_THE_CALENDAR;
        return Optional.of(new ToolOutput(live, Map.of(noteKey, reason)));
    }

    /**
     * 넣은 카드가 만든(또는 반영한) 일정 하나 — 일정 칸에 카드 참조가 오면 관문이 이것으로 읽는다. 하나로 정해지지 않거나, 반영하지 않았거나,
     * 그 일정을 지금 볼 수 없으면 비어 있다.
     */
    public Optional<UUID> scheduleOf(AgentPrincipal principal, UUID proposalId) {
        return proposals
                .findByIdAndUserId(proposalId, principal.userId())
                .filter(card -> card.status() == ProposalStatus.ACCEPTED && card.type() != ProposalType.CANCEL)
                .map(card -> liveSchedulesOf(principal.userId(), card))
                .filter(live -> live.size() == 1)
                .map(live -> live.getFirst().schedule().id());
    }

    /** 일정 칸에 온 카드 참조(p1)를 그 카드가 만든 일정으로 읽는 길({@link #scheduleOf}). */
    public RefAlias cardAsSchedule() {
        return new RefAlias(AssistantKinds.PROPOSAL, AssistantKinds.SCHEDULE, this::scheduleOf);
    }

    /** 고쳐 말한 사슬의 끝 카드. 고쳐지지 않은 카드면 그 카드다. */
    private Optional<ScheduleProposal> latestOf(UUID userId, UUID proposalId) {
        Optional<ScheduleProposal> card = proposals.findByIdAndUserId(proposalId, userId);
        for (int hop = 0; hop < MAX_REVISIONS; hop++) {
            if (card.isEmpty()
                    || card.get().status() != ProposalStatus.CORRECTED
                    || card.get().correctedById() == null) {
                return card;
            }
            card = proposals.findByIdAndUserId(card.get().correctedById(), userId);
        }
        return card;
    }

    /** 이 카드가 달력에 남긴 일정 중 지금 이 사람이 볼 수 있는 것. 지운 일정은 보이지 않는다. */
    private List<ViewedSchedule> liveSchedulesOf(UUID userId, ScheduleProposal card) {
        List<UUID> ids = card.type() == ProposalType.CREATE
                ? Optional.ofNullable(schedules
                                .findIdsByInterpretationIds(userId, List.of(card.id()))
                                .get(card.id()))
                        .map(List::of)
                        .orElse(List.of())
                : card.targetScheduleIds();
        return ids.stream().flatMap(id -> viewed(userId, id).stream()).toList();
    }

    private Optional<ViewedSchedule> viewed(UUID userId, UUID scheduleId) {
        try {
            return Optional.of(viewSchedule.view(userId, scheduleId));
        } catch (ScheduleNotFoundException gone) {
            return Optional.empty();
        }
    }
}
