package com.jaeychoi.omnime.domain.roster.view;

import java.util.List;

/**
 * 이 모임에서 이 사람이 볼 근무표 카드들(화면 6-2). 볼 근무표가 없으면 비어 있다 — 근무하지 않는 멤버에게는 늘 비어 있다.
 *
 * @param cards 진행 중인 것(게시 전) 먼저 기간 시작 차례, 그다음 게시된 것 기간 시작 차례
 * @param pastCount 기간이 끝난 게시된 근무표 수 — 칸 맨 아래 "지난 근무표 N개"로 접는다
 * @param owner 보는 사람이 모임장이다 — 오늘 근무의 이름을 차단 관계여도 보인다({@link PublishedDay})
 */
public record RosterCards(List<RosterCard> cards, int pastCount, boolean owner) {

    public RosterCards {
        cards = List.copyOf(cards);
    }
}
