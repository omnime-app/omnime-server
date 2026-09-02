package com.jaeychoi.omnime.infrastructure.integration;

import java.time.Duration;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 제공자에게 나가는 HTTP 클라이언트를 만든다. <b>이 클래스가 있는 이유는 타임아웃 하나뿐이다.</b>
 *
 * <p>부트가 주는 {@code RestClient.Builder}에는 연결·읽기 타임아웃이 없다. 그대로 쓰면 제공자가 응답을
 * 붙들고 있는 동안 요청 스레드가 함께 붙들린다 — <b>실제로 그런 일이 있었다.</b> 비밀번호가 다른 곳에서
 * 초기화되어 토큰이 죽은 Webex 연동에서 대화방 목록을 열었더니, 오류도 빈 목록도 아니고 화면이 계속
 * 로딩만 했다.
 *
 * <p>이것은 그 화면 하나의 문제가 아니다. 사용자 요청 경로에서 일어나므로 응답 없는 제공자 하나가
 * 톰캣 스레드를 하나씩 먹고, 충분히 쌓이면 <b>제공자와 무관한 요청까지 함께 멈춘다.</b> 타임아웃이 있어야
 * 실패가 실패로 끝난다.
 *
 * <p>만드는 자리를 한 곳으로 모은 이유는 <b>빠뜨릴 수 있기 때문이다.</b> 여기 오기 전에는 다섯 개의
 * 클라이언트가 각자 {@code builder.build()}를 불렀고 다섯 개 전부 타임아웃이 없었다. 제공자를 붙이는
 * 사람이 기억해야 하는 일로 두면 언젠가 다시 빠진다.
 *
 * <p>값은 {@code infrastructure:push}·{@code infrastructure:holiday}와 같다. 셋이 다른 값을 쓸 이유가
 * 없고, 다르면 어느 것이 기준인지 알 수 없다.
 */
public final class IntegrationHttpClients {

    /** 연결이 서지 않는 것은 빨리 안다. 이보다 오래 걸리는 제공자는 없다. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /**
     * 응답을 기다리는 한도. 제공자들이 방 목록을 주는 데 걸리는 시간은 대개 1~2초이고, 이보다 오래
     * 걸리는 응답을 기다려 봐야 그 사이 사용자는 이미 화면을 떠난다.
     */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private IntegrationHttpClients() {}

    public static RestClient create(RestClient.Builder builder) {
        return create(builder, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    /** 타임아웃을 받는 쪽은 시험용이다. 실제 값으로 기다리는 시험은 그 값만큼 느리다. */
    static RestClient create(RestClient.Builder builder, Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        // 원본 빌더를 건드리지 않는다. 부트가 만든 그 인스턴스는 이 모듈 밖에서도 주입되므로,
        // 여기서 설정을 얹으면 남의 클라이언트까지 함께 바뀐다.
        return builder.clone().requestFactory(requestFactory).build();
    }
}
