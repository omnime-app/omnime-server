package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InviteReplies;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/**
 * 참여 답 판단 — 실측한 모양 그대로 묻고(상태 글·질문), 문턱대로 가른다. 대상은 요청마다, 답도 요청마다다 — 섞인 답이 카드마다 다른 답이 된다.
 */
class JevInviteRepliesTest {

    private static final UUID USER_ID = UUID.randomUUID();
    /** 2026-10-23(금) 14:00 서울 — 실측과 같은 때. */
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 10, 23, 14, 0, 0, 0, ZoneId.of("Asia/Seoul"));

    private static final OpenInvites.Invite RUN = invite("한강 10km", "2026-10-25T07:00:00+09:00", "러닝 크루");
    private static final OpenInvites.Invite PARTY = invite("송년회", "2026-10-31T20:00:00+09:00", "독서 모임");
    private static final OpenInvites.Invite NIGHT = invite("야간 러닝", "2026-10-28T21:00:00+09:00", "러닝 크루");

    private final List<DecisionRequest> asked = new ArrayList<>();
    private final Map<String, Decision.Answer> answers = new HashMap<>();

    @Test
    void asksWithTheMeasuredStateAndOneTargetAndChoiceQuestionPerInvite() {
        answers.put("route_answer", yes(0.97));

        replies(List.of(RUN, PARTY, NIGHT)).read(USER_ID, "일요일 러닝 갈게", NOW, false);

        DecisionRequest request = asked.getFirst();
        assertThat(request.state())
                .isEqualTo("today=2026-10-23 Fri, this week=2026-10-19..2026-10-25\n"
                        + "invites:\n"
                        + "i1 러닝 크루 · 한강 10km · 2026-10-25 Sun 07:00\n"
                        + "i2 독서 모임 · 송년회 · 2026-10-31 Sat 20:00\n"
                        + "i3 러닝 크루 · 야간 러닝 · 2026-10-28 Wed 21:00\n"
                        + "message: 일요일 러닝 갈게");
        assertThat(request.questions())
                .containsOnlyKeys(
                        "route_answer", "target_i1", "choice_i1", "target_i2", "choice_i2", "target_i3", "choice_i3");
        assertThat(request.caller().orElseThrow().prompt())
                .isEqualTo("route-answer-2026-10-23+answer-target-2026-10-23+answer-choice-2026-10-23");
    }

    /** 문턱 0.6 아래는 참여 답이 아니다 — 지금 길로 간다. */
    @Test
    void isNotAReplyBelowTheThreshold() {
        answers.put("route_answer", yes(0.55));

        assertThat(replies(List.of(RUN, PARTY)).read(USER_ID, "러닝 재밌겠다", NOW, false))
                .isEmpty();
    }

    /** "일요일은 못 가고 수요일은 갈게" — 가리킨 요청마다 그 요청의 답. */
    @Test
    void givesEachPointedInviteItsOwnAnswer() {
        answers.put("route_answer", yes(0.96));
        answers.put("target_i1", yes(0.9));
        answers.put("target_i2", yes(0.1));
        answers.put("target_i3", yes(0.92));
        answers.put("choice_i1", choice("DECLINE", 1.0));
        answers.put("choice_i2", choice("DECLINE", 0.5));
        answers.put("choice_i3", choice("JOIN", 1.0));

        InviteReplies.Reply reply = replies(List.of(RUN, PARTY, NIGHT))
                .read(USER_ID, "일요일은 못 가고 수요일은 갈게", NOW, false)
                .orElseThrow();

        assertThat(reply.answered())
                .containsExactly(new InviteReplies.Answered(RUN, "DECLINE"), new InviteReplies.Answered(NIGHT, "JOIN"));
    }

    /** 열린 요청이 하나면 가리키는지 묻지 않아도 그것이다. 답의 확신이 낮으면 비운다(카드가 두 버튼을 다 둔다). */
    @Test
    void theOnlyInviteIsTheTargetAndALowConfidenceAnswerIsLeftOpen() {
        answers.put("route_answer", yes(0.8));
        answers.put("target_i1", yes(0.2));
        answers.put("choice_i1", choice("JOIN", 0.6));

        InviteReplies.Reply reply =
                replies(List.of(RUN)).read(USER_ID, "갈 수 있을 것 같아", NOW, false).orElseThrow();

        assertThat(reply.answered()).containsExactly(new InviteReplies.Answered(RUN, null));
    }

    /** 어느 것인지 정하지 못하면 고르기 카드 — 후보는 열린 요청, 답은 모두 같고 확신할 때만 미리 고른다. */
    @Test
    void picksNothingAndOffersTheInvitesWhenItCannotTellWhich() {
        answers.put("route_answer", yes(0.94));
        answers.put("target_i1", yes(0.3));
        answers.put("target_i2", yes(0.2));
        answers.put("choice_i1", choice("JOIN", 1.0));
        answers.put("choice_i2", choice("JOIN", 0.98));

        InviteReplies.Reply reply =
                replies(List.of(RUN, PARTY)).read(USER_ID, "참석할게요", NOW, false).orElseThrow();

        assertThat(reply.answered()).isEmpty();
        assertThat(reply.candidates()).containsExactly(RUN, PARTY);
        assertThat(reply.candidateAnswer()).isEqualTo("JOIN");
    }

    /** 열린 요청이 없으면 묻지 않는다 — 그 사람의 요청은 지금과 같다. */
    @Test
    void doesNotAskWithoutOpenInvites() {
        assertThat(replies(List.of()).read(USER_ID, "일요일 러닝 갈게", NOW, false)).isEmpty();
        assertThat(asked).isEmpty();
    }

    /** 부르지 못하면 참여 답이 아닌 것으로 본다 — 지금 길로 간다. */
    @Test
    void aFailedDecisionFallsBackToTheUsualRoute() {
        DecisionGateway failing = request -> {
            throw new IllegalStateException("jev down");
        };
        JevInviteReplies replies = new JevInviteReplies(userId -> List.of(RUN), failing, PromptSource.bundled(), 0.6);

        assertThat(replies.read(USER_ID, "일요일 러닝 갈게", NOW, false)).isEmpty();
    }

    private JevInviteReplies replies(List<OpenInvites.Invite> open) {
        DecisionGateway gateway = request -> {
            asked.add(request);
            return new Decision(answers, "typesafe/jev-1.13", AiUsage.unreported());
        };
        return new JevInviteReplies(userId -> open, gateway, PromptSource.bundled(), 0.6);
    }

    private static OpenInvites.Invite invite(String title, String startAt, String team) {
        return new OpenInvites.Invite(
                UUID.randomUUID(), title, OffsetDateTime.parse(startAt), false, UUID.randomUUID(), team, "#FF8A00");
    }

    private static Decision.Answer yes(double probability) {
        return new Decision.Answer(null, Math.max(probability, 1 - probability), probability);
    }

    private static Decision.Answer choice(String value, double confidence) {
        return new Decision.Answer(value, confidence, null);
    }
}
