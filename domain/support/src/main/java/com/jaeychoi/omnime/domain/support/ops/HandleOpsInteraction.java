package com.jaeychoi.omnime.domain.support.ops;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.SupportCase;
import com.jaeychoi.omnime.domain.support.SupportCases;
import com.jaeychoi.omnime.domain.support.decide.DecideSupportCase;
import com.jaeychoi.omnime.domain.support.decide.Decision;
import com.jaeychoi.omnime.domain.support.decide.OpsInteraction;
import com.jaeychoi.omnime.domain.support.reply.GuardHit;
import com.jaeychoi.omnime.domain.support.reply.ReplyTemplates;

import lombok.RequiredArgsConstructor;

/**
 * 운영 채널의 요청 하나. 채널은 몇 초 안에 응답을 받아야 하므로 둘로 나눈다.
 *
 * <ol>
 *   <li>{@link #respond} — 바로 답한다. 주소 확인이면 그대로, 글을 써야 하는 버튼([답변]·문의의 [중간 안내])이면 초안을 채운 창을,
 *       나머지는 "처리 중"을
 *   <li>{@link #complete} — "처리 중"을 돌려준 요청을 뒤에서 실행하고, 원래 메시지를 고치고, 누른 사람에게만 결과 한 줄을 보인다
 * </ol>
 */
@RequiredArgsConstructor
public class HandleOpsInteraction {

    private final OpsInteractionGateway gateway;
    private final SupportCases cases;
    private final DecideSupportCase decide;
    private final PostSupportCase post;
    private final ReplyTemplates templates;
    private final com.jaeychoi.omnime.domain.support.investigate.InvestigateAlert investigateAlert;

    /** 바로 돌려줄 응답과, 뒤에서 할 일이 있는가. */
    public record Response(String body, boolean completeLater) {}

    public Response respond(OpsInbound inbound) {
        return switch (inbound) {
            case OpsInbound.Ping ping -> new Response(gateway.pong(), false);
            case OpsInbound.Unknown unknown -> new Response(gateway.notice("이 요청은 다루지 않아요."), false);
            case OpsInbound.Pressed pressed -> pressed(pressed);
            case OpsInbound.AlertPressed alert -> new Response(gateway.deferred(), true);
        };
    }

    private Response pressed(OpsInbound.Pressed pressed) {
        if (pressed.button().modal()) {
            return new Response(gateway.deferred(), true);
        }
        Optional<String> prefill = prefillFor(pressed);
        if (prefill.isPresent()) {
            String title = pressed.decision() == CaseDecision.REPLY ? "답변" : "중간 안내";
            return new Response(
                    gateway.modal(
                            ButtonIds.modal(
                                    pressed.button().caseId(),
                                    pressed.decision(),
                                    pressed.button().version()),
                            title,
                            "사용자에게 보낼 말",
                            prefill.get()),
                    false);
        }
        return new Response(gateway.deferred(), true);
    }

    /** 창을 띄울 버튼이면 채울 초안. 문의의 [답변]은 [확인] 말(없으면 [무시] 말)을, [중간 안내]는 정해 둔 말을 채운다. */
    private Optional<String> prefillFor(OpsInbound.Pressed pressed) {
        if (pressed.decision() != CaseDecision.REPLY && pressed.decision() != CaseDecision.PROGRESS_NOTE) {
            return Optional.empty();
        }
        Optional<SupportCase> found = cases.find(pressed.button().caseId());
        if (found.isEmpty() || found.get().kind() != CaseKind.INQUIRY) {
            return Optional.empty();
        }
        SupportCase supportCase = found.get();
        if (pressed.decision() == CaseDecision.PROGRESS_NOTE) {
            return Optional.of(templates.inquiryProgress());
        }
        return Optional.of(supportCase
                .replyOnConfirm()
                .or(supportCase::replyOnDismiss)
                .orElseGet(() -> templates.dismiss(supportCase.topic())));
    }

    /** "처리 중"을 돌려준 요청을 뒤에서 마친다. */
    public void complete(OpsInbound inbound) {
        switch (inbound) {
            case OpsInbound.Pressed pressed -> complete(pressed);
            case OpsInbound.AlertPressed alert -> gateway.reply(alert.replyRef(), investigateAlert.investigate(alert));
            default -> {}
        }
    }

    private void complete(OpsInbound.Pressed pressed) {
        Decision decision = decide.decide(new OpsInteraction(
                pressed.button().caseId(),
                pressed.decision(),
                pressed.button().version(),
                pressed.channelUserRef(),
                pressed.text(),
                false));
        if (decision instanceof Decision.Done) {
            post.refresh(pressed.button().caseId());
        }
        gateway.reply(pressed.replyRef(), say(decision));
    }

    /** 운영자에게 보일 한 줄. */
    static String say(Decision decision) {
        return switch (decision) {
            case Decision.Done done -> done.state().closed() ? "처리했어요. 사용자에게 답이 갔어요." : "처리했어요.";
            case Decision.NotAuthorized none -> "버튼을 누를 권한이 없어요. 콘솔에서 운영자 짝을 맺어 주세요.";
            case Decision.NotFound none -> "이 건을 찾지 못했어요.";
            case Decision.AlreadyClosed closed -> "이미 처리된 건이에요.";
            case Decision.NotApplicable notApplicable -> "지금은 할 수 없어요. 메시지가 바뀌었을 수 있어요.";
            case Decision.GuardWarning warning -> "보내지 않았어요. 사용자에게 가면 안 되는 내용이 있어요(" + describe(warning.hits())
                    + "). 고쳐서 다시 눌러 주세요.";
            case Decision.ProgressLimitReached limit -> "중간 안내는 " + limit.max() + "번까지예요.";
            case Decision.Failed failed -> "처리하지 못했어요. 다시 눌러 주세요.";
        };
    }

    private static String describe(Map<GuardHit, Integer> hits) {
        return hits.entrySet().stream()
                .map(entry -> name(entry.getKey()) + " " + entry.getValue())
                .collect(Collectors.joining(", "));
    }

    private static String name(GuardHit hit) {
        return switch (hit) {
            case EMAIL -> "이메일";
            case PHONE -> "전화번호";
            case CARD_NUMBER -> "카드 번호";
            case IDENTIFIER -> "식별자";
            case SECRET_LIKE -> "토큰 모양";
            case NETWORK -> "주소";
            case CODE -> "코드";
            case SQL -> "SQL";
            case ENV_NAME -> "설정 이름";
            case VENDOR -> "업체 이름";
            case INTERNAL_TERM -> "내부 용어";
            case CANARY -> "지시문 표식";
            case FOREIGN_NAME -> "다른 회원 닉네임";
        };
    }
}
