package com.jaeychoi.omnime.app.api.logging;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 접근 로그 설정. {@code enabled}가 끄는 것은 요청 완료 한 줄뿐이고, 상관 id는 계속 붙는다 —
 * 이유는 {@link RequestTraceFilter}에 적혀 있다.
 *
 * <p>{@code excludedPaths}는 <b>기계가 부르는 자리</b>를 걷어낸다. 헬스체크는 인스턴스가 살아 있는
 * 동안 몇 초마다 오고, 스펙 문서는 값이 바뀌지 않는다. 이런 줄이 섞이면 로그가 커지는 것보다 사람이
 * 읽기를 포기하는 쪽이 먼저 온다.
 */
@ConfigurationProperties(prefix = "access-log")
public record AccessLogProperties(boolean enabled, List<String> excludedPaths) {

    public AccessLogProperties {
        excludedPaths = excludedPaths == null ? List.of() : List.copyOf(excludedPaths);
    }
}
