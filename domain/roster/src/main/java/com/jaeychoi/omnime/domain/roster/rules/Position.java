package com.jaeychoi.omnime.domain.roster.rules;

/**
 * 포지션 하나(바리스타·캐셔·주방). {@code id}는 근무 규칙 안에서 필요 인원·멤버·배정이 이 포지션을 가리키는 열쇠이고 앱이 정한다 —
 * 이름을 바꿔도 가리킴이 끊기지 않게 이름과 따로 둔다.
 *
 * @param shortName 배정 표 칸에 근무 약칭과 함께 보이는 짧은 이름("D바"의 "바")
 */
public record Position(String id, String name, String shortName) {

    static final int MAX_NAME_LENGTH = 20;
    static final int MAX_SHORT_NAME_LENGTH = 3;

    public Position {
        RuleBook.requireId(id);
        name = RuleBook.requireName(name, MAX_NAME_LENGTH, "position name");
        shortName = RuleBook.requireName(shortName, MAX_SHORT_NAME_LENGTH, "position short name");
    }
}
