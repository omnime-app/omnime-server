package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Optional;
import java.util.UUID;

/**
 * 모델이 말한 <b>종류 이름</b>을 사용자의 종류로 맞춘다. "운동으로 옮겨줘"의 "운동"이 이 사용자의 어느 종류인지.
 *
 * <p>종류는 {@code domain:category}의 것이고 이 모듈은 그 모듈을 알지 못해 포트로 둔다. 맞추는 규칙은 새 일정에 종류를
 * 추천할 때와 같다(이름이 그대로 나오면 그것, 여럿이면 긴 이름) — 규칙이 둘이면 같은 말이 경로마다 다른 종류가 된다.
 * 확신이 서지 않으면 비운다.
 */
public interface CategoryNameLookup {

    /** 맞추지 않는 구현. 종류 목록이 없는 시험이 쓴다. */
    CategoryNameLookup NONE = (userId, name) -> Optional.empty();

    Optional<UUID> categoryNamed(UUID userId, String name);
}
