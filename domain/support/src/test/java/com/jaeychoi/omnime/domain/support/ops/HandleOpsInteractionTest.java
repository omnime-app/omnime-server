package com.jaeychoi.omnime.domain.support.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.CaseState;
import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.InMemorySupportCases;
import com.jaeychoi.omnime.domain.support.ReportAction;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.decide.CaseExecutor;
import com.jaeychoi.omnime.domain.support.decide.DecideSupportCase;
import com.jaeychoi.omnime.domain.support.decide.Operator;
import com.jaeychoi.omnime.domain.support.reply.GuardSettings;
import com.jaeychoi.omnime.domain.support.reply.ReplyGuard;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

/** 바로 돌려줄 응답(주소 확인·창·처리 중)과 뒤에서 하는 실행 — 메시지 고치기와 누른 사람에게만 보이는 한 줄. */
class HandleOpsInteractionTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();

    private final InMemorySupportCases cases = new InMemorySupportCases();
    private final RecordingGateway gateway = new RecordingGateway();
    private final RecordingChannel channel = new RecordingChannel();
    private final List<String> answers = new ArrayList<>();
    private final ReplyTemplates templates = new ReplyTemplates();
    private final DecideSupportCase decide = new DecideSupportCase(
            cases,
            ref -> ref.equals("op") ? Optional.of(new Operator(ADMIN, "지민", true)) : Optional.empty(),
            new CaseExecutor() {
                @Override
                public void answerInquiry(SupportCase supportCase, Operator operator, String text) {
                    answers.add(text);
                }

                @Override
                public void resolveReport(
                        SupportCase supportCase,
                        Operator operator,
                        ReportAction action,
                        Optional<Integer> suspendDays) {}

                @Override
                public void answerAutomatically(SupportCase supportCase, String text) {}

                @Override
                public void sendProgressNote(SupportCase supportCase, String text) {}
            },
            new ReplyGuard(new GuardSettings("", Set.of(), Set.of()), userId -> Set.of()),
            templates,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final PostSupportCase post = new PostSupportCase(
            cases,
            new CaseDetails() {
                @Override
                public Optional<CaseDetails.Inquiry> inquiry(UUID inquiryId) {
                    return Optional.empty();
                }

                @Override
                public Optional<CaseDetails.Report> report(SupportCase.ReportTarget target) {
                    return Optional.empty();
                }
            },
            new CaseViews(new SupportSettings(true, 10, false, false)),
            channel,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final HandleOpsInteraction handle = new HandleOpsInteraction(
            gateway,
            cases,
            decide,
            post,
            templates,
            new com.jaeychoi.omnime.domain.support.investigate.InvestigateAlert(
                    ref -> Optional.empty(),
                    alert -> Optional.empty(),
                    new com.jaeychoi.omnime.domain.support.investigate.EvidenceCheck(),
                    new CaseViews(new SupportSettings(true, 10, false, false)),
                    channel,
                    Clock.fixed(NOW, ZoneOffset.UTC)));

    @Test
    void answersAPingRightAway() {
        assertThat(handle.respond(new OpsInbound.Ping())).isEqualTo(new HandleOpsInteraction.Response("pong", false));
    }

    @Test
    void opensAPrefilledWindowForAReplyAndCompletesTheSubmissionLater() {
        SupportCase inquiry = cases.put(inquiry());

        HandleOpsInteraction.Response window =
                handle.respond(press(inquiry, CaseDecision.REPLY, false, Optional.empty()));
        assertThat(window.completeLater()).isFalse();
        assertThat(window.body()).startsWith("modal:m:" + inquiry.id()).contains(templates.dismiss(CaseTopic.BUG));

        OpsInbound.Pressed submitted = press(inquiry, CaseDecision.REPLY, true, Optional.of("고쳐 쓴 답"));
        assertThat(handle.respond(submitted).completeLater()).isTrue();
        handle.complete(submitted);

        assertThat(answers).containsExactly("고쳐 쓴 답");
        assertThat(gateway.replies).containsExactly("처리했어요. 사용자에게 답이 갔어요.");
        assertThat(channel.updates).hasSize(1);
        assertThat(channel.updates.getFirst().buttons()).isEmpty();
    }

    @Test
    void tellsOnlyThePresserWhenTheyMayNotPress() {
        SupportCase inquiry = cases.put(inquiry());
        OpsInbound.Pressed stranger = new OpsInbound.Pressed(
                new ButtonIds.Pressed(inquiry.id(), CaseDecision.DISMISS, inquiry.version(), false),
                "stranger",
                "reply-1",
                Optional.empty());

        handle.complete(stranger);

        assertThat(gateway.replies).singleElement().asString().contains("권한이 없어요");
        assertThat(channel.updates).isEmpty();
        assertThat(answers).isEmpty();
    }

    private SupportCase inquiry() {
        SupportCase supportCase = new SupportCase(
                UUID.randomUUID(),
                CaseKind.INQUIRY,
                Optional.of(UUID.randomUUID()),
                Optional.empty(),
                UUID.randomUUID(),
                CaseState.AWAITING,
                1,
                CaseTopic.BUG,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.of(templates.dismiss(CaseTopic.BUG)),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                NOW);
        cases.recordOpsMessage(supportCase.id(), "msg-1");
        return supportCase;
    }

    private static OpsInbound.Pressed press(
            SupportCase supportCase, CaseDecision decision, boolean modal, Optional<String> text) {
        return new OpsInbound.Pressed(
                new ButtonIds.Pressed(supportCase.id(), decision, supportCase.version(), modal), "op", "reply-1", text);
    }

    private static final class RecordingGateway implements OpsInteractionGateway {
        final List<String> replies = new ArrayList<>();

        @Override
        public OpsInbound parse(byte[] body, Map<String, String> headers) {
            return new OpsInbound.Unknown();
        }

        @Override
        public String pong() {
            return "pong";
        }

        @Override
        public String deferred() {
            return "deferred";
        }

        @Override
        public String notice(String text) {
            return "notice:" + text;
        }

        @Override
        public String modal(String id, String title, String label, String prefill) {
            return "modal:" + id + ":" + prefill;
        }

        @Override
        public void reply(String replyRef, String text) {
            replies.add(text);
        }
    }

    private static final class RecordingChannel implements OpsChannel {
        final List<OpsCaseView> updates = new ArrayList<>();

        @Override
        public Optional<String> post(CaseKind kind, OpsCaseView view) {
            return Optional.of("msg-" + UUID.randomUUID());
        }

        @Override
        public void update(String messageRef, OpsCaseView view) {
            updates.add(view);
        }

        @Override
        public void thread(String messageRef, OpsCaseView view) {}
    }
}
