package com.jaeychoi.omnime.domain.support.investigate;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 근거 한 조각. 번호({@code e1}, {@code e2} …)는 서버가 매긴다 — 모델이 지어낸 번호는 장부에 없으므로 쓰이지 않는다. 글은 이미 가렸다.
 *
 * @param source 어느 도구에서 왔나(기록·요청 이력 …)
 */
public record Evidence(String id, String source, Optional<Instant> at, String text) {
    public Evidence {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(source, "source");
        at = at == null ? Optional.empty() : at;
        text = text == null ? "" : text;
    }
}
