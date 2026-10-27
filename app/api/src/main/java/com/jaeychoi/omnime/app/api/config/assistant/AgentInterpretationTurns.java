package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.AgentPrincipal;
import com.jaeychoi.omnime.domain.assistant.conversation.AnswerTurn;
import com.jaeychoi.omnime.domain.assistant.conversation.Picked;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationAnswer;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.AssistantTurns;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

import lombok.RequiredArgsConstructor;

/**
 * AI 대화의 글 요청을 안내 에이전트가 답한다. 신원은 작업 행의 userId로만 만든다 — 대기열에는 작업 id만 있고, 작업 행은 요청을 받을
 * 때 로그인 토큰에서 적었다.
 *
 * <p>@모임·#일정으로 고른 것은 참조로 바꿔 그 자리 뒤에 붙인다({@link Picked}) — 보이는 것만. 받을 때 이미 한 번 걸렀고
 * (MentionAccess), 그사이 모임을 나갔을 수 있어 턴이 시작될 때 다시 본다.
 *
 * <p>에이전트가 아직 다루지 못하는 요청은 맡지 않는다(해석 길이 답한다). 도구가 생기는 차례로 옮긴다(설계 문서 옮기는 순서):
 * 사진(모델에게 사진을 보내는 도구 없음), 메모 첨부, 메신저 묶음, 상세 분석.
 */
@RequiredArgsConstructor
public final class AgentInterpretationTurns implements AssistantTurns {
    private final AnswerTurn answerTurn;
    private final ScheduleProposalRepository proposals;
    private final UserTimezoneResolver timezones;

    @Override
    public Optional<InterpretationAnswer> answer(InterpretationJob job) {
        if (!handles(job)) {
            return Optional.empty();
        }
        StringBuilder text = new StringBuilder();
        List<Picked> picked = new ArrayList<>();
        for (InterpretationMessage message : job.messages()) {
            if (!text.isEmpty()) {
                text.append('\n');
            }
            int offset = text.length();
            text.append(message.text());
            message.mentions()
                    .forEach(mention -> picked.add(new Picked(
                            mention.kind() == MessageMention.Kind.TEAM ? AssistantKinds.TEAM : AssistantKinds.SCHEDULE,
                            mention.id(),
                            offset + mention.start(),
                            mention.length(),
                            Optional.ofNullable(mention.occurrenceDate()).map(day -> "occurrence " + day))));
        }
        AnswerTurn.Turn turn = answerTurn.answer(
                AgentPrincipal.of(job.userId(), AgentChannel.APP),
                timezones.timezoneOf(job.userId()),
                AssistantAgents.GUIDE.key(),
                text.toString(),
                picked,
                Optional.ofNullable(job.inputSource()),
                Optional.of(job.id()));
        List<ScheduleProposal> made = turn.produced().stream()
                .filter(item -> item.kind().equals(AssistantKinds.PROPOSAL))
                .map(item -> proposals.findByIdAndUserId(item.id(), job.userId()))
                .flatMap(Optional::stream)
                .toList();
        if (made.isEmpty() && turn.answer().isEmpty()) {
            // 상한에서 멈췄거나 말 없이 끝났다. 앱이 빈손의 문구를 값으로 만든다 — 서버가 문장을 지어 보내지 않는다.
            throw new NoScheduleFoundException(InterpretationFailureReason.NOTHING_TO_CHANGE);
        }
        return Optional.of(InterpretationAnswer.answering(made, turn.answer().orElse(null)));
    }

    static boolean handles(InterpretationJob job) {
        return job.purpose() == InterpretationPurpose.INTERPRET
                && job.roomOrigin() == null
                && job.objectKeys().isEmpty()
                && job.messages().stream()
                        .allMatch(message -> message.memos().isEmpty()
                                && message.text() != null
                                && !message.text().isBlank());
    }
}
