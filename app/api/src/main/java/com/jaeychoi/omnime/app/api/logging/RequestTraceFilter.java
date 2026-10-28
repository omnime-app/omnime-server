package com.jaeychoi.omnime.app.api.logging;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 요청 하나에 식별자를 붙이고, 끝났을 때 한 줄로 남긴다. 운영 채널 알림과 파일 로그와 클라이언트가 받은
 * 응답을 <b>같은 id</b>로 이을 수 있게 하는 것이 이 필터의 목적이다 — 알림에 찍힌 id를 파일에서
 * 그대로 grep하면 그 요청이 남긴 모든 줄이 나온다.
 *
 * <p><b>식별자는 스위치와 무관하게 항상 붙인다.</b> {@code access-log.enabled}가 끄는 것은 완료
 * 한 줄뿐이다. 스위치를 끈 김에 id까지 사라지면, 정작 시끄러워서 껐던 그 환경에서 에러가 났을 때
 * 이을 실마리가 없다.
 *
 * <p><b>남기는 것은 메서드·경로·상태·소요 시간·사용자 id뿐이다.</b> 쿼리스트링과 본문은 남기지
 * 않는다 — 검색어와 일정 텍스트가 거기 들어 있고, 이 저장소는 사용자 입력을 로그에 남기지 않는다.
 * 헤더도 싣지 않는다. {@code Authorization}·{@code Cookie}·소셜 {@code id_token}이 거기 있어서
 * "민감한 것만 골라 빼는" 방식은 한 번 빠뜨리는 날 그대로 유출이 된다.
 *
 * <p>5xx는 {@code WARN}으로 남긴다. 같은 실패를 {@code ERROR}로 한 번 더 부르면 운영 채널에 같은 사건이
 * 두 통 간다 — 예외 자체는 이미 그것을 던진 자리에서 남는다.
 *
 * <p>{@code MaintenanceFilter}가 {@code HIGHEST_PRECEDENCE}에 있어 이 필터는 그 바로 안이다.
 * 점검 모드로 끊긴 503은 접근 로그에 남지 않는다 — 그건 사고가 아니라 우리가 켜 둔 상태다.
 */
@Slf4j
@RequiredArgsConstructor
public class RequestTraceFilter extends OncePerRequestFilter {

    /** 이 요청을 가리키는 상관 id. 파일 로그 패턴과 운영 채널 알림이 같은 키를 읽는다. */
    public static final String REQUEST_ID_KEY = "requestId";

    /** 인증이 끝난 뒤 {@link AuthenticatedUserFilter}가 채운다. */
    public static final String USER_ID_KEY = "userId";

    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    /**
     * 앞단 프록시가 붙여 준 id는 이어받되 모양을 검사한다. 헤더 값은 클라이언트가 정하는 문자열이라
     * 그대로 통과시키면 줄바꿈을 섞어 로그 한 줄을 위조할 수 있다.
     */
    private static final Pattern SAFE_REQUEST_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final AccessLogProperties properties;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request);
        MDC.put(REQUEST_ID_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        long startedAt = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            logCompletion(request, response, startedAt);
            MDC.remove(REQUEST_ID_KEY);
        }
    }

    private void logCompletion(HttpServletRequest request, HttpServletResponse response, long startedAt) {
        if (!properties.enabled() || excluded(request.getRequestURI())) {
            return;
        }
        long tookMillis = (System.nanoTime() - startedAt) / 1_000_000L;
        int status = response.getStatus();
        String userId = AuthenticatedUserFilter.userIdOf(request);
        if (status >= 500) {
            log.warn(
                    "{} {} -> {} in {}ms user={}",
                    request.getMethod(),
                    request.getRequestURI(),
                    status,
                    tookMillis,
                    userId);
            return;
        }
        log.info(
                "{} {} -> {} in {}ms user={}",
                request.getMethod(),
                request.getRequestURI(),
                status,
                tookMillis,
                userId);
    }

    private boolean excluded(String path) {
        return properties.excludedPaths().stream().anyMatch(pattern -> PATH_MATCHER.match(pattern, path));
    }

    private static String resolveRequestId(HttpServletRequest request) {
        String inbound = request.getHeader(REQUEST_ID_HEADER);
        if (inbound != null && SAFE_REQUEST_ID.matcher(inbound).matches()) {
            return inbound;
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
