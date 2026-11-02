package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.app.api.config.assistant.ProposeCreateTool.NewSchedule;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolItem;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 새 일정 여럿을 한 번에 제안한다(2026-10-31 사용자, 기획 omni-photo-chips-with-caption Q6). 사진 한 장의 학원 시간표처럼 일정이 여럿이면 모델은
 * 이 도구를 한 번 부른다 — 하나씩 부르면 한 응답의 도구 호출 수({@code AgentLimits})와 실행 시간에 걸려 카드 상한(15)에 닿지 못했다.
 *
 * <p><b>항목 하나는 새 일정 하나짜리 도구({@link ProposeCreateTool})와 같은 길이다</b> — 입력 칸·검사·음력·같은 날 같은 일정·저신뢰·자동 반영
 * ({@code proposeForAgent}의 제안 규칙)·남의 글을 읽은 턴의 확인 카드({@link ProposalDesk}) 모두 그대로다. 어긋난 항목은 그것만 빠지고 결과의
 * {@code skipped}에 차례·까닭이 남는다.
 *
 * <p><b>정렬하고 자르는 것은 코드다</b>(정해진 규칙은 모델이 아니라 코드로). 모델이 섞어 내거나 더 많이 내도 날짜·시각 순(종일은 그날 맨 앞)으로
 * 줄 세워 앞에서부터 이 응답에 남은 카드 수({@link ToolInput#proposalsLeft} — 관문이 상한 {@code interpretation.max-events}에서 이 응답이 이미
 * 만든 수를 뺀 것)만큼만 만든다. 남은 것이 있으면 {@code more}·{@code left_out}·{@code made_until}(마지막으로 만든 카드의 시작)을 돌려준다 —
 * 모델이 "15개를 먼저 만들었어요. 일정이 더 있어요."라고 말한다.
 *
 * <p><b>사진 이어 찾기</b>(2026-11-02): 만든 카드의 정렬 기준과 "더 있음"을 이번 턴의 {@link
 * com.jaeychoi.omnime.domain.assistant.tool.TurnContinuation}에 적는다 — 요청이 끝나면 그 요청에 기준으로 남는다. 이어 찾는 턴이면 기준보다
 * 이른 항목을 {@code skipped}({@value #BEFORE_CURSOR})로 뺀다.
 */
@RequiredArgsConstructor
public final class ProposeCreatesTool implements AgentTool {
    static final String NAME = "propose_creates";
    /** 이어 찾는 턴에서 기준 시각보다 이르거나 기준 시각에 이미 만든 항목 — 앞 턴이 만들었다. */
    static final String BEFORE_CURSOR = "BEFORE_CURSOR";

    private static final ToolSpec SPEC = new ToolSpec(
            NAME,
            "Propose new schedules, one item each, all in this one call. Each may be added at once or wait for the"
                    + " user's confirmation, by the user's settings. The server keeps date order and makes only the cards"
                    + " this answer has left; then the result has more: true.",
            List.of(ToolParam.objects("items", "the new schedules", ProposeCreateTool.SPEC.params())),
            "일정 제안 만드는 중");

    /** 날짜·시각 순. 종일은 그날 맨 앞(같은 날 0시의 시각 일정보다도 앞), 같으면 보낸 차례. */
    private static final Comparator<Ready> ORDER = Comparator.comparing(Ready::sortKey, OffsetDateTime.timeLineOrder())
            .thenComparing(ready -> !ready.draft().allDay())
            .thenComparingInt(Ready::position);

    private final ProposeCreateTool single;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    /** 날짜·시각 순으로 만드므로 어디까지 만들었는지가 곧 다음에 이어 찾을 기준이다. */
    @Override
    public boolean continuable() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        List<Map<String, Object>> skipped = new ArrayList<>();
        List<Ready> ready = new ArrayList<>();
        for (ToolItem item : input.items("items")) {
            if (item.input().isEmpty()) {
                skipped.add(skip(item.position(), "", ToolCallOutcome.INVALID_INPUT.modelError(), item.problem()));
                continue;
            }
            ToolInput fields = item.input().get();
            try {
                ready.add(new Ready(item.position(), single.draftOf(fields, context)));
            } catch (ToolRejectedException wrong) {
                skipped.add(skip(
                        item.position(),
                        fields.text("title").orElse(""),
                        wrong.outcome().modelError(),
                        wrong.detail()));
            }
        }
        ready.sort(ORDER);
        // 이어 찾는 턴이면 기준보다 이른 항목과 기준 시각에 이미 만든 항목은 앞 턴이 만들었다 — 모델이 다시 내도 코드가 버린다. 같은 시각의 다른
        // 일정은 남는다.
        if (context.continuation().after().isPresent()) {
            List<Ready> kept = new ArrayList<>();
            for (Ready next : ready) {
                if (context.continuation()
                        .alreadyMade(next.sortKey().toInstant(), next.draft().title())) {
                    skipped.add(skip(next.position(), next.draft().title(), BEFORE_CURSOR, ""));
                } else {
                    kept.add(next);
                }
            }
            ready = kept;
        }

        int left = input.proposalsLeft();
        int made = 0;
        int leftOut = 0;
        Ready last = null;
        List<ToolEntity> entities = new ArrayList<>();
        for (int i = 0; i < ready.size(); i++) {
            if (made >= left) {
                leftOut = ready.size() - i;
                break;
            }
            Ready next = ready.get(i);
            int before = context.trail().all().size();
            ToolOutput offered = single.offer(next.draft(), context);
            int produced = context.trail().all().size() - before;
            if (produced > 0) {
                made += produced;
                last = next;
                context.continuation().made(next.sortKey().toInstant());
                offered.entities().forEach(entity -> entities.add(labelled(entity, next)));
                continue;
            }
            // 같은 날 같은 일정(그 일정을 돌려준다)·제안이 성립하지 않음 — 카드를 쓰지 않았으니 다음 항목이 그 자리를 쓴다.
            entities.addAll(offered.entities());
            skipped.add(skip(
                    next.position(),
                    next.draft().title(),
                    String.valueOf(offered.notes().getOrDefault("not_proposed", "NOT_PROPOSED")),
                    ""));
        }

        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("proposed", made);
        if (!skipped.isEmpty()) {
            notes.put("skipped", skipped);
        }
        if (leftOut > 0) {
            context.continuation().more();
            notes.put("more", true);
            notes.put("left_out", leftOut);
            notes.put("made_until", startOf(last.draft()));
        }
        return new ToolOutput(entities, notes);
    }

    /** 만든 카드에 이름과 시작을 붙인다 — 여럿 중 어느 카드인지 모델이 알아보고, 앞 턴을 줄여 실을 때도 남는다. */
    private static ToolEntity labelled(ToolEntity entity, Ready ready) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", ready.draft().title());
        fields.put("start", startOf(ready.draft()));
        fields.putAll(entity.fields());
        return new ToolEntity(entity.kind(), entity.id(), fields);
    }

    /** 입력과 같은 모양 — 종일은 "2026-11-04", 시각은 "2026-11-04T19:00"(그 사람의 시간대). */
    static String startOf(NewSchedule draft) {
        LocalDateTime local = draft.startAt()
                .atZoneSameInstant(draft.zone())
                .toLocalDateTime()
                .truncatedTo(ChronoUnit.MINUTES);
        return draft.allDay() ? local.toLocalDate().toString() : local.toString();
    }

    private static Map<String, Object> skip(int position, String title, String reason, String detail) {
        Map<String, Object> skip = new LinkedHashMap<>();
        skip.put("item", position);
        if (!title.isBlank()) {
            skip.put("title", title);
        }
        skip.put("reason", reason);
        if (!detail.isBlank()) {
            skip.put("detail", detail);
        }
        return skip;
    }

    /** 제안할 차례를 기다리는 항목. */
    private record Ready(int position, NewSchedule draft) {
        OffsetDateTime sortKey() {
            return draft.sortKey();
        }
    }
}
