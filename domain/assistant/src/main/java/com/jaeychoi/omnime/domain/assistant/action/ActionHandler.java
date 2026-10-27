package com.jaeychoi.omnime.domain.assistant.action;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 확인 받은 일 한 종류를 실행한다. 앱 화면이 쓰는 유스케이스를 <b>확인한 사람</b>의 id로 부른다 — 권한 검사(모임장인가, 모임이 아직
 * 있는가)는 그 유스케이스가 그때 다시 한다. 남길 때 본 것을 믿지 않는다.
 *
 * <p>규칙에 걸리면 그 유스케이스의 예외를 그대로 던진다. 앱의 같은 화면과 같은 오류가 된다.
 */
public interface ActionHandler {

    String kind();

    /** @return 사람에게 돌려줄 것(새 모임 id 등). 없으면 비어 있다 */
    Optional<JsonNode> execute(UUID userId, JsonNode payload);
}
