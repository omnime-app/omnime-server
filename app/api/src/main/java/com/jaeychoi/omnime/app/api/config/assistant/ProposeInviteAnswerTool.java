package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.OpenInvites;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleInterpretationService;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;

import lombok.RequiredArgsConstructor;

/**
 * 참여 요청에 답하는 카드 한 장. 불참은 만든 사람에게 알림이 가서 언제나 사람이 누른다. 요청은 지금 나에게 열린 것({@link OpenInvites})
 * 중에서만 고른다 — 보이는 모임 일정이어도 열린 요청이 아니면 답 카드를 만들지 않는다.
 *
 * <p>고른 요청과 같은 날 같은 이름의 열린 요청이 또 있으면(다른 모임의 "토요일 러닝") 답하지 않고 둘 다 돌려준다
 * ({@code SEVERAL_INVITES_MATCH}) — 지시문의 "둘 이상 맞으면 묻기"를 코드로(2026-10-28 점검 D).
 */
@RequiredArgsConstructor
public final class ProposeInviteAnswerTool implements AgentTool {
    private static final Set<String> ANSWERS = Set.of("JOIN", "DECLINE");
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_invite_answer",
            "Propose the user's answer to an open group invite. The user confirms it on a card.",
            List.of(
                    ToolParam.ref("invite", AssistantKinds.INVITE, "the invite from list_open_invites"),
                    ToolParam.optionalText("answer", "JOIN or DECLINE; leave out if unsure"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "참여 답 만드는 중");

    private final OpenInvites openInvites;
    private final ScheduleInterpretationService interpretation;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID userId = context.principal().userId();
        UUID scheduleId = input.ref("invite");
        Optional<String> answer = input.text("answer");
        if (answer.isPresent() && !ANSWERS.contains(answer.get())) {
            throw ToolRejectedException.invalidInput("answer must be JOIN or DECLINE");
        }
        List<OpenInvites.Invite> open = openInvites.of(userId);
        Optional<OpenInvites.Invite> invite =
                open.stream().filter(one -> one.scheduleId().equals(scheduleId)).findFirst();
        if (invite.isEmpty()) {
            return ToolOutput.note("not_proposed", "INVITE_NOT_OPEN");
        }
        ZoneId zone = timezones.timezoneOf(userId);
        List<OpenInvites.Invite> alike = open.stream()
                .filter(one -> sameDayAndName(one, invite.get(), zone))
                .toList();
        if (alike.size() > 1) {
            return new ToolOutput(
                    alike.stream().map(one -> entityOf(one, zone)).toList(),
                    Map.of("not_proposed", "SEVERAL_INVITES_MATCH"));
        }
        ScheduleProposal card = interpretation.answerInviteForAgent(
                userId,
                invite.get(),
                answer.orElse(null),
                ProposalDesk.confidenceOf(input),
                context.original(),
                "agent:" + context.agentKey(),
                "agent");
        context.trail().produced(AssistantKinds.PROPOSAL, card.id());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("type", card.type().name());
        fields.put("applied", false);
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.PROPOSAL, card.id(), fields)));
    }

    private static boolean sameDayAndName(OpenInvites.Invite one, OpenInvites.Invite other, ZoneId zone) {
        return one.startAt() != null
                && other.startAt() != null
                && one.startAt()
                        .atZoneSameInstant(zone)
                        .toLocalDate()
                        .equals(other.startAt().atZoneSameInstant(zone).toLocalDate())
                && normalized(one.title()).equals(normalized(other.title()));
    }

    private static String normalized(String title) {
        return title == null ? "" : title.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
    }

    private static ToolEntity entityOf(OpenInvites.Invite invite, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", invite.title() == null ? "" : invite.title());
        ScheduleFields.when(fields, invite.startAt(), null, invite.allDay(), zone);
        fields.put("group", invite.teamName() == null ? "" : invite.teamName());
        return new ToolEntity(AssistantKinds.INVITE, invite.scheduleId(), fields);
    }
}
