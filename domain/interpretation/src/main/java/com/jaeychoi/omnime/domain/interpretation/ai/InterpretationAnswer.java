package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

/**
 * 요청 하나의 답 — 에이전트가 남긴 제안과 말 답. <b>둘 중 하나는 있다.</b> 모두 없는 요청은 답이 아니라 빈손이라
 * {@code NoScheduleFoundException}으로 끝난다.
 *
 * @param proposals 남긴 제안. 만든 차례다. 말로만 답했으면 비어 있다
 */
public record InterpretationAnswer(
        List<ScheduleProposal> proposals,
        /** 에이전트가 한 말 답. 메신저처럼 사람이 보지 않는 길에는 없다. */
        String said) {

    public InterpretationAnswer {
        proposals = List.copyOf(proposals);
        said = said == null || said.isBlank() ? null : said.strip();
        if (proposals.isEmpty() && said == null) {
            throw new IllegalArgumentException("an answer carries proposals or words");
        }
    }

    /** 에이전트의 답 — 제안과 말. */
    public static InterpretationAnswer answering(List<ScheduleProposal> proposals, String said) {
        return new InterpretationAnswer(proposals, said);
    }

    /** 제안만 낸 답(분석·메신저). */
    public static InterpretationAnswer proposing(List<ScheduleProposal> proposals) {
        return new InterpretationAnswer(proposals, null);
    }

    public Optional<String> saidText() {
        return Optional.ofNullable(said);
    }

    /** 잡이 결과로 가리킬 첫 제안. 말로만 답했으면 비어 있다. */
    public Optional<UUID> firstProposalId() {
        return proposals.stream().findFirst().map(ScheduleProposal::id);
    }
}
