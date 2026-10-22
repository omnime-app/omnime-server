package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.interpretation.ai.ItemWhen;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.conversation.ConversationWindow;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.ListRequestProposals;
import com.jaeychoi.omnime.domain.interpretation.job.MessageMention;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarEntry;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewLookup;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewReply;
import com.jaeychoi.omnime.domain.interpretation.view.ListRequestViews;
import com.jaeychoi.omnime.domain.interpretation.view.NumberedEntry;
import com.jaeychoi.omnime.domain.interpretation.view.ViewItem;

import lombok.RequiredArgsConstructor;

/**
 * 대화 요청 하나가 읽힐 때 붙일 <b>앞 턴</b>(EARLIER)을 그린다. 워커가 모델을 부르기 전에 부른다.
 *
 * <p><b>어떤 턴인가.</b> 대화 요청({@link InterpretationJob#conversational})에만 있다 — 메신저·공유하기·분석·재시도는 대화의 말이
 * 아니다. 대화 화면과 같은 경계({@link ConversationWindow}, 자정을 넘겨 이어진 대화 포함) 안에서 이 요청보다 먼저 만든 턴
 * ({@link InterpretationJob#inConversation}) 중 <b>끝난 것</b>(DONE·NO_SCHEDULE·FAILED)의 마지막 {@value #TURNS}개다. 붙잡혔거나
 * 기다리거나 도는 턴은 모델이 볼 답이 없다. 빈손으로 끝난 턴은 말만 싣고 줄은 없다.
 *
 * <p><b>턴마다 어떤 줄인가</b>(턴마다 {@value #PER_TURN}줄, 모두 {@value #TOTAL}줄까지, 같은 일정은 처음 것 하나).
 *
 * <ol>
 *   <li>보기의 답 — 대화가 그린 그대로(남긴 차례, 지금 모습, 지운 줄은 빠짐). 표시는 없다.
 *   <li>제안 — 대기 중인 새 일정은 초안 그대로({@code pending}), 수락한 새 일정은 만든 일정의 지금 모습({@code added}), 변경·취소·
 *       하위 작업은 가리킨 일정의 지금 모습(표시 없음, 거절·되돌림은 뺌). 거절·되돌림·고쳐진 새 일정은 없다.
 * </ol>
 *
 * <p><b>번호.</b> 보기의 답이 있는 가장 최근 턴은 대화에 보인 번호를 <b>그대로</b> 쓴다(지운 줄 때문에 사이가 비어도) — 사용자는 그
 * 목록을 보고 "2번"이라고 한다. 나머지 줄은 오래된 턴부터 그때까지 쓴 가장 큰 번호 다음을 받는다. 그래서 번호는 겹치지 않는다. 같은
 * 일정이 앞 턴에도 있으면 그 보기의 번호가 이긴다 — 사용자가 본 번호가 사라지면 안 된다.
 *
 * <p><b>길이.</b> 말은 한 마디 {@value #SAID_MAX}자, 한 턴 {@value #TURN_SAID_MAX}자, 제목은 {@value #TITLE_MAX}자에서 자른다. 그래도
 * 줄 열다섯이 모두 길면 블록이 900토큰 남짓이 된다(o200k_base 실측) — 어림 토큰({@link #weightOf})이 {@value #TOKEN_BUDGET}을 넘으면
 * <b>오래된 턴의 줄부터</b> 뺀다. 번호는 다시 매기지 않는다(빠진 번호는 비어 있을 뿐이다). 대화에 보인 번호를 쓰는 보기의 줄은 빼지
 * 않는다 — 사용자가 방금 본 목록이다. 어림은 넉넉하게 잡아, 가장 긴 경우를 잘라 낸 블록이 실측 459토큰이고 초안 모양의 보통 블록은
 * 124토큰이다(2026-09-29).
 *
 * <p><b>고른 일정.</b> 이번 말에서 {@code #}으로 고른 일정은 앞 턴이 없어도(대화의 첫 말이어도) {@code picked} 줄로 싣는다 — 지금
 * 모습(반복 일정은 고른 회차)이고, 번호는 앞 턴의 가장 큰 번호 다음이다. 지웠거나 이제 볼 수 없는 일정도 번호를 받는다
 * ({@value #UNAVAILABLE}) — 모델이 그 번호를 가리켜야 다른 일정을 짐작해 찾지 않고 "선택한 일정을 찾지 못했어요"로 끝난다. 고른 줄은
 * 길이를 맞출 때 빼지 않는다(사용자가 직접 정한 대상이다). 고른 일정이 다섯이어도 줄 다섯이라 어림 120토큰 안이다.
 *
 * <p>조회는 턴 수와 무관하다 — 경계 한 번, 턴 한 번, 제안 한 번, 보기 둘(답·지금 모습), 만든 일정 한 번, 일정의 지금 모습 한 번,
 * 고른 일정 한 번.
 */
@RequiredArgsConstructor
public class BuildEarlierConversation {

    static final int TURNS = 3;
    static final int PER_TURN = 5;
    static final int TOTAL = 15;
    static final int SAID_MAX = 80;
    static final int TURN_SAID_MAX = 100;
    static final int TITLE_MAX = 30;
    /** 블록의 어림 토큰 상한({@link #weightOf}). 넘으면 오래된 턴의 줄부터 뺀다. */
    static final int TOKEN_BUDGET = 600;
    /** 지웠거나 이제 볼 수 없는 고른 일정의 줄. */
    static final String UNAVAILABLE = "(unavailable)";

    private final InterpretationJobRepository jobs;
    private final ConversationWindow window;
    private final ListRequestProposals requestProposals;
    private final ListRequestViews requestViews;
    private final CalendarViewLookup calendar;
    private final CreatedScheduleLookup createdSchedules;
    private final UserTimezoneResolver timezones;

    public EarlierConversation of(InterpretationJob job) {
        if (!job.conversational()) {
            return EarlierConversation.none();
        }
        UUID userId = job.userId();
        List<MessageMention> mentioned = pickedIn(job);
        List<InterpretationJob> turns = jobs.findFinishedConversationTurns(
                        userId, window.startOf(userId), job.id(), TURNS)
                .reversed();
        if (turns.isEmpty() && mentioned.isEmpty()) {
            return EarlierConversation.none();
        }
        ZoneId zone = timezones.timezoneOf(userId);
        if (turns.isEmpty()) {
            return new EarlierConversation(List.of(), pickedEntries(userId, mentioned, 0, zone));
        }
        Map<UUID, List<ScheduleProposal>> proposals = requestProposals.byRequest(userId, turns);
        Map<UUID, CalendarViewReply> views = requestViews.byRequest(
                userId, turns.stream().map(InterpretationJob::id).toList());
        Map<UUID, UUID> created = createdSchedules.createdFrom(
                userId,
                proposals.values().stream()
                        .flatMap(List::stream)
                        .filter(proposal ->
                                proposal.type() == ProposalType.CREATE && proposal.status() == ProposalStatus.ACCEPTED)
                        .map(ScheduleProposal::id)
                        .toList());
        Map<UUID, CalendarEntry> schedules = currentOf(userId, proposals.values(), created);

        UUID pivot = turns.reversed().stream()
                .map(InterpretationJob::id)
                .filter(id -> views.containsKey(id) && !views.get(id).items().isEmpty())
                .findFirst()
                .orElse(null);
        Numbering numbering = new Numbering();
        Map<UUID, List<EarlierEntry>> entries = new LinkedHashMap<>();
        turns.forEach(turn -> entries.put(turn.id(), new ArrayList<>()));
        if (pivot != null) {
            for (NumberedEntry shown : views.get(pivot).items()) {
                numbering.reserve(shown.entry().scheduleId(), shown.number());
                entries.get(pivot).add(entry(shown.number(), EarlierItemKind.SCHEDULE, shown.entry(), zone, null));
            }
        }
        for (InterpretationJob turn : turns) {
            List<EarlierEntry> placed = entries.get(turn.id());
            for (Candidate candidate :
                    candidatesOf(turn, turn.id().equals(pivot), views, proposals, created, schedules)) {
                if (placed.size() >= PER_TURN || numbering.used() >= TOTAL) {
                    break;
                }
                numbering.next(candidate.id()).ifPresent(number -> placed.add(candidate.at(number, zone)));
            }
        }
        int pivotShown = pivot == null ? 0 : views.get(pivot).items().size();
        List<EarlierEntry> picked = pickedEntries(userId, mentioned, numbering.highest(), zone);
        EarlierConversation earlier = withinBudget(turns, entries, pivot, pivotShown, picked);
        return earlier.isEmpty() ? EarlierConversation.none() : earlier;
    }

    /** 이번 요청의 말에서 고른 일정. 글에 나온 차례이고, 같은 일정의 같은 회차는 한 번이다. */
    private static List<MessageMention> pickedIn(InterpretationJob job) {
        Set<ViewItem> seen = new HashSet<>();
        return job.messages().stream()
                .flatMap(message -> message.mentions().stream())
                .filter(mention -> mention.kind() == MessageMention.Kind.SCHEDULE)
                .filter(mention -> seen.add(new ViewItem(mention.id(), mention.occurrenceDate())))
                .toList();
    }

    /** 고른 일정의 줄. 번호는 {@code after} 다음부터 차례다. 지금 모습을 한 번에 읽는다. */
    private List<EarlierEntry> pickedEntries(UUID userId, List<MessageMention> mentioned, int after, ZoneId zone) {
        if (mentioned.isEmpty()) {
            return List.of();
        }
        List<ViewItem> items = mentioned.stream()
                .map(mention -> new ViewItem(mention.id(), mention.occurrenceDate()))
                .toList();
        Map<ViewItem, CalendarEntry> current = calendar.current(userId, items);
        List<EarlierEntry> picked = new ArrayList<>();
        int number = after;
        for (ViewItem item : items) {
            number++;
            CalendarEntry schedule = current.get(item);
            picked.add(
                    schedule == null
                            ? new EarlierEntry(
                                    new EarlierItem(number, EarlierItemKind.PICKED, item.scheduleId()), UNAVAILABLE)
                            : entry(number, EarlierItemKind.PICKED, schedule, zone, null));
        }
        return picked;
    }

    /**
     * 어림 토큰이 {@value #TOKEN_BUDGET} 안에 들 때까지 오래된 턴의 줄을 뒤에서부터 뺀다. 번호를 그대로 쓰는 보기의 줄은 남긴다. 말은
     * 이미 잘라 두어 줄을 다 빼면 반드시 든다.
     */
    private static EarlierConversation withinBudget(
            List<InterpretationJob> turns,
            Map<UUID, List<EarlierEntry>> entries,
            UUID pivot,
            int pivotShown,
            List<EarlierEntry> picked) {
        while (true) {
            EarlierConversation drawn = new EarlierConversation(
                    turns.stream()
                            .map(turn -> new EarlierTurn(saidOf(turn), entries.get(turn.id())))
                            .toList(),
                    picked);
            if (weightOf(drawn.block()) <= TOKEN_BUDGET) {
                return drawn;
            }
            InterpretationJob oldest = turns.stream()
                    .filter(turn -> entries.get(turn.id()).size() > (turn.id().equals(pivot) ? pivotShown : 0))
                    .findFirst()
                    .orElse(null);
            if (oldest == null) {
                return drawn;
            }
            // 번호를 그대로 쓰는 턴은 보기의 줄이 앞에 있고 제안 줄이 뒤에 붙는다 — 뒤에서 빼면 보기의 줄은 남는다.
            entries.get(oldest.id()).removeLast();
        }
    }

    /**
     * 어림 토큰. o200k_base에서 한글 문장은 한 글자에 0.8토큰 남짓, 숫자·기호·영문은 0.5토큰 남짓이라(2026-09-29 실측) 넉넉하게 1과
     * 0.5로 센다. 모델에게 보내기 전에 세는 값이라 토크나이저를 들이지 않는다.
     */
    static int weightOf(String text) {
        double weight = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            weight += codePoint < 0x80 ? 0.5 : 1.0;
            i += Character.charCount(codePoint);
        }
        return (int) Math.ceil(weight);
    }

    /** 제안이 가리키거나 만든 일정의 지금 모습. 한 번에 읽는다. 지웠거나 이제 볼 수 없는 일정은 키가 없다. */
    private Map<UUID, CalendarEntry> currentOf(
            UUID userId, Collection<List<ScheduleProposal>> proposals, Map<UUID, UUID> created) {
        Set<UUID> ids = new HashSet<>(created.values());
        proposals.stream()
                .flatMap(List::stream)
                .filter(BuildEarlierConversation::pointsAtSchedules)
                .forEach(proposal -> ids.addAll(proposal.targetScheduleIds()));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return calendar
                .current(userId, ids.stream().map(id -> new ViewItem(id, null)).toList())
                .entrySet()
                .stream()
                .collect(Collectors.toMap(entry -> entry.getKey().scheduleId(), Map.Entry::getValue));
    }

    /** 변경·취소·하위 작업 중 거절·되돌리지 않은 것 — 가리킨 일정이 그 턴의 답이다. */
    private static boolean pointsAtSchedules(ScheduleProposal proposal) {
        return proposal.type() != ProposalType.CREATE
                && proposal.status() != ProposalStatus.REJECTED
                && proposal.status() != ProposalStatus.REVERTED;
    }

    /** 한 턴의 줄 후보, 싣는 차례대로 — 보기의 답(번호를 그대로 쓰는 턴이면 이미 실었다), 그다음 제안. */
    private static List<Candidate> candidatesOf(
            InterpretationJob turn,
            boolean pivot,
            Map<UUID, CalendarViewReply> views,
            Map<UUID, List<ScheduleProposal>> proposals,
            Map<UUID, UUID> created,
            Map<UUID, CalendarEntry> schedules) {
        List<Candidate> candidates = new ArrayList<>();
        CalendarViewReply view = views.get(turn.id());
        if (view != null && !pivot) {
            view.items().forEach(shown -> candidates.add(Candidate.of(shown.entry(), null)));
        }
        for (ScheduleProposal proposal : proposals.getOrDefault(turn.id(), List.of())) {
            if (proposal.type() == ProposalType.CREATE) {
                if (proposal.status() == ProposalStatus.PENDING) {
                    candidates.add(new Candidate(
                            EarlierItemKind.PROPOSAL, proposal.id(), null, proposal.proposedSchedule(), "pending"));
                } else if (proposal.status() == ProposalStatus.ACCEPTED && created.containsKey(proposal.id())) {
                    CalendarEntry schedule = schedules.get(created.get(proposal.id()));
                    if (schedule != null) {
                        candidates.add(Candidate.of(schedule, "added"));
                    }
                }
                continue;
            }
            if (pointsAtSchedules(proposal)) {
                proposal.targetScheduleIds().stream()
                        .map(schedules::get)
                        .filter(Objects::nonNull)
                        .forEach(schedule -> candidates.add(Candidate.of(schedule, null)));
            }
        }
        return candidates;
    }

    /**
     * 그 턴에 사용자가 한 말. 말마다 적은 글이고, 글이 없는 말은 함께 보낸 메모, 그것도 없으면 사진이다. 분석은 일정 화면의 버튼이라
     * 한 말이 없다({@code (analyze)}). 한 마디 {@value #SAID_MAX}자, 한 턴 {@value #TURN_SAID_MAX}자에서 자른다.
     */
    private static List<String> saidOf(InterpretationJob turn) {
        if (turn.purpose() == InterpretationPurpose.ANALYZE) {
            return List.of("(analyze)");
        }
        List<String> said = new ArrayList<>();
        int room = TURN_SAID_MAX;
        for (InterpretationMessage message : turn.messages()) {
            String words = wordsOf(message);
            if (words.isEmpty() || room <= 0) {
                continue;
            }
            String cut = clipped(words, Math.min(SAID_MAX, room));
            room -= cut.length();
            said.add(cut);
        }
        return said.isEmpty() ? List.of("") : said;
    }

    private static String wordsOf(InterpretationMessage message) {
        if (message.text() != null && !message.text().isBlank()) {
            return message.text().strip();
        }
        String memos = message.memos().stream()
                .map(memo -> memo.text() == null ? "" : memo.text().strip())
                .filter(text -> !text.isEmpty())
                .collect(Collectors.joining(" "));
        if (!memos.isEmpty()) {
            return memos;
        }
        return message.objectKeys().isEmpty() ? "" : "(photo)";
    }

    /** 글자(코드 포인트) 기준으로 자른다. 잘랐으면 끝에 {@code …}를 단다. */
    private static String clipped(String text, int max) {
        if (text.codePointCount(0, text.length()) <= max) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, Math.max(max - 1, 0))) + "…";
    }

    private static EarlierEntry entry(
            int number, EarlierItemKind kind, CalendarEntry schedule, ZoneId zone, String mark) {
        String kindName = schedule.kind() == null ? null : schedule.kind().name();
        return new EarlierEntry(
                new EarlierItem(number, kind, schedule.scheduleId()),
                line(
                        schedule.title(),
                        new ItemWhen(schedule.startAt(), schedule.endAt(), schedule.allDay()),
                        kindName,
                        mark,
                        zone));
    }

    /**
     * {@code 치과 · 2026-09-29 all day · pending}. 때는 분석 지시문의 ITEM 줄과 같은 모양이다({@link ItemWhen}). 할 일은 끝이 아니라
     * 마감이라 {@code TODO due …}로, 그 밖의 성격은 보통 일정이 아닐 때만 뒤에 붙인다.
     */
    private static String line(String title, ItemWhen when, String kind, String mark, ZoneId zone) {
        List<String> parts = new ArrayList<>();
        parts.add(clipped(title == null ? "" : title.strip(), TITLE_MAX));
        if ("TODO".equals(kind)) {
            parts.add("TODO due " + (when.allDay() ? when.dayIn(zone) : when.startIn(zone)));
        } else {
            String at = when.in(zone);
            if (!at.isEmpty()) {
                parts.add(at);
            }
            if (kind != null && !"PLAIN".equals(kind)) {
                parts.add(kind);
            }
        }
        if (mark != null) {
            parts.add(mark);
        }
        return String.join(" · ", parts);
    }

    /**
     * 한 턴의 줄 후보 하나 — 일정이면 지금 모습, 대기 중인 새 일정이면 초안이다.
     *
     * @param mark {@code pending}·{@code added}. 없으면 비어 있다
     */
    private record Candidate(EarlierItemKind kind, UUID id, CalendarEntry schedule, ScheduleDraft draft, String mark) {

        static Candidate of(CalendarEntry schedule, String mark) {
            return new Candidate(EarlierItemKind.SCHEDULE, schedule.scheduleId(), schedule, null, mark);
        }

        EarlierEntry at(int number, ZoneId zone) {
            if (schedule != null) {
                return entry(number, kind, schedule, zone, mark);
            }
            return new EarlierEntry(
                    new EarlierItem(number, kind, id),
                    line(
                            draft.title(),
                            new ItemWhen(draft.startAt(), draft.endAt(), draft.isAllDay()),
                            draft.kind().name(),
                            mark,
                            zone));
        }
    }

    /**
     * 번호 매기기. 보기의 번호를 먼저 잡아 두고({@link #reserve}), 나머지는 그때까지 쓴 가장 큰 번호 다음이다. 같은 것(일정·제안
     * id)은 한 번만 번호를 받는다.
     */
    private static final class Numbering {
        private final Set<UUID> seen = new HashSet<>();
        private int highest;
        private int used;

        void reserve(UUID id, int number) {
            seen.add(id);
            highest = Math.max(highest, number);
            used++;
        }

        java.util.Optional<Integer> next(UUID id) {
            if (!seen.add(id)) {
                return java.util.Optional.empty();
            }
            used++;
            return java.util.Optional.of(++highest);
        }

        int used() {
            return used;
        }

        /** 지금까지 쓴 가장 큰 번호. 고른 일정은 이 다음을 받는다. */
        int highest() {
            return highest;
        }
    }
}
