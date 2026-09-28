package com.jaeychoi.omnime.domain.interpretation.earlier;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.node.TextNode;

/**
 * 지금 대화의 <b>앞 턴</b>(EARLIER) — 모델이 "아니 4시로", "그거 취소", "2번 11시로"를 앞에서 본 것에 잇게 하는 번호 붙은 줄들.
 * 가르기와 변경 지시문에 REFERENCE와 INPUT 사이로 들어간다.
 *
 * <pre>
 * EARLIER
 * user: "내일 치과" -&gt; [3] 치과 · 2026-09-29 all day · pending
 * user: "10월 6일 일정 뭐 있어?" -&gt; [1] 주간 회의 · 2026-10-06 10:00-11:00 [2] 보고서 마감 · TODO due 2026-10-06
 * </pre>
 *
 * <p>만드는 규칙(어떤 턴·어떤 줄·번호)은 {@link BuildEarlierConversation}에 있다. 여기는 그린 결과와 번호 표다 — 번호를 푸는 쪽은
 * {@link #item}으로 <b>모델이 본 그 표</b>를 읽는다.
 *
 * @param turns 오래된 턴부터
 */
public record EarlierConversation(List<EarlierTurn> turns) {

    private static final EarlierConversation NONE = new EarlierConversation(List.of());

    public EarlierConversation {
        turns = List.copyOf(turns);
    }

    /** 앞 턴이 없는 요청 — 대화 요청이 아니거나(메신저·공유·분석·재시도), 대화의 첫 턴이거나, 번호를 붙일 줄이 없다. */
    public static EarlierConversation none() {
        return NONE;
    }

    /** 번호 표 — 모델이 본 번호 전부, 글에 나온 차례다. */
    public List<EarlierItem> items() {
        return turns.stream()
                .flatMap(turn -> turn.entries().stream())
                .map(EarlierEntry::item)
                .toList();
    }

    /** 모델이 댄 번호가 가리키는 것. 표에 없는 번호면 빈 값이다. */
    public Optional<EarlierItem> item(int number) {
        return items().stream().filter(item -> item.number() == number).findFirst();
    }

    /** 번호를 붙인 줄이 하나도 없다. 그러면 지시문에 싣지 않는다. */
    public boolean isEmpty() {
        return items().isEmpty();
    }

    /**
     * 지시문에 싣는 글. 비었으면 빈 글이고, 있으면 {@code EARLIER} 머리와 턴마다 한 줄, 끝에 줄바꿈이다. 사용자의 말은 INPUT과 같이
     * 따옴표로 감싼다(JSON 문자열) — 말 속의 따옴표·줄바꿈이 줄을 깨지 않게.
     */
    public String block() {
        if (isEmpty()) {
            return "";
        }
        StringBuilder block = new StringBuilder("EARLIER\n");
        for (EarlierTurn turn : turns) {
            block.append("user:");
            turn.said().forEach(said -> block.append(' ').append(new TextNode(said)));
            if (!turn.entries().isEmpty()) {
                block.append(" ->")
                        .append(turn.entries().stream()
                                .map(entry -> " [" + entry.item().number() + "] " + entry.text())
                                .collect(Collectors.joining()));
            }
            block.append('\n');
        }
        return block.toString();
    }
}
