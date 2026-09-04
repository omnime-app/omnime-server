package com.jaeychoi.omnime.domain.schedule.exception;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 제목이 비었거나(공백뿐인 것도 포함) 컬럼이 담을 수 있는 길이를 넘었다.
 *
 * <p>이 검사가 DTO가 아니라 도메인에 있는 이유는 생성과 수정이 같은 규칙을 써야 하기 때문이다.
 * 생성 DTO에만 {@code @NotBlank}를 걸어 두면 수정으로 만들 수 있는 상태가 생성으로는 만들 수 없는
 * 상태가 되고, 그런 일정은 목록에서 이름 없는 칸으로 남는다.
 */
public class InvalidScheduleTitleException extends DomainException {

    public InvalidScheduleTitleException(String reason) {
        super("Schedule title is invalid: " + reason);
    }
}
