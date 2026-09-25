package com.jaeychoi.omnime.infrastructure.integration.band;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.poll.PolledPost;
import com.jaeychoi.omnime.domain.integration.poll.PolledPostPage;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostReader;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostsThrottledException;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostsUnavailableException;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationTokenInQuery;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 밴드 하나의 글을 마지막으로 고친 순으로 읽는다({@code GET /v2/band/posts}, 문서: "sorted by last modified date").
 *
 * <p>보내는 파라미터는 문서의 것뿐이다 — 첫 쪽은 {@code access_token}·{@code band_key}·{@code locale}, 다음
 * 쪽은 응답의 {@code next_params} 가운데 {@code after}·{@code limit}을 더한다. 방 id가 곧 {@code band_key}다.
 *
 * <p>실패는 셋으로 가른다. {@code 10401}(토큰 없음·만료)은 다시 연결해야 하고, {@code 1001}·{@code 1002}·
 * {@code 1003}(앱 한도·사용자 한도·연속 호출)은 물러서야 하고, 나머지는 이번에만 못 읽은 것이다.
 *
 * <p><b>토큰이 주소에 있다.</b> 연결 실패 예외는 가린 메시지만 옮기고 원래 예외를 달지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class HttpBandPostReader implements RoomPostReader {

    static final String PROVIDER_KEY = "naver-band";

    private static final int UNAUTHORIZED = 10401;
    private static final Set<Integer> THROTTLED = Set.of(1001, 1002, 1003);

    private final RestClient restClient;
    private final BandPostsProperties posts;
    private final String accessTokenParameter;

    @Override
    public String providerKey() {
        return PROVIDER_KEY;
    }

    @Override
    public PolledPostPage read(IntegrationConnection connection, String externalRoomId, String cursor) {
        BandPostsResponse response;
        try {
            response = restClient
                    .get()
                    .uri(uri(connection.accessToken(), externalRoomId, cursor))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(BandPostsResponse.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)) {
                throw new IntegrationAccessTokenRejectedException("naver-band rejected the access token with 401");
            }
            throw new RoomPostsUnavailableException(
                    "naver-band posts answered " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new RoomPostsUnavailableException(
                    "naver-band posts could not be reached: " + IntegrationTokenInQuery.redact(e.getMessage()));
        }
        return page(response);
    }

    private static PolledPostPage page(BandPostsResponse response) {
        if (response == null) {
            throw new RoomPostsUnavailableException("naver-band posts answered with no body");
        }
        if (!response.isSuccess()) {
            Integer code = response.resultCode();
            if (code != null && code == UNAUTHORIZED) {
                throw new IntegrationAccessTokenRejectedException("naver-band rejected the access token with 10401");
            }
            if (code != null && THROTTLED.contains(code)) {
                throw new RoomPostsThrottledException("naver-band posts throttled with result_code " + code);
            }
            throw new RoomPostsUnavailableException("naver-band posts failed with result_code " + code);
        }
        BandPostsResponse.Data data = response.resultData();
        List<BandPostsResponse.Item> items = data == null || data.items() == null ? List.of() : data.items();
        List<PolledPost> posts = items.stream()
                .filter(item -> item.postKey() != null && !item.postKey().isBlank())
                .map(item -> new PolledPost(
                        item.postKey(),
                        BandPostText.clean(item.content()),
                        item.createdAt() == null ? null : Instant.ofEpochMilli(item.createdAt())))
                .toList();
        return new PolledPostPage(posts, cursorOf(data));
    }

    private URI uri(String accessToken, String bandKey, String cursor) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(posts.url())
                .queryParam("band_key", encoded(bandKey))
                .queryParam("locale", encoded(posts.locale()));
        paramsOf(cursor).forEach((name, value) -> builder.queryParam(name, encoded(value)));
        return IntegrationTokenInQuery.withToken(builder.build(true).toUri(), accessTokenParameter, accessToken);
    }

    /** 다음 쪽 파라미터를 쿼리 문자열 하나로 접어 둔다. 도메인은 안을 모른 채 그대로 돌려준다. */
    private static String cursorOf(BandPostsResponse.Data data) {
        if (data == null || data.paging() == null || data.paging().nextParams() == null) {
            return null;
        }
        BandPostsResponse.NextParams next = data.paging().nextParams();
        if (next.after() == null || next.after().isBlank()) {
            return null;
        }
        String cursor = "after=" + encoded(next.after());
        return next.limit() == null || next.limit().isBlank() ? cursor : cursor + "&limit=" + encoded(next.limit());
    }

    private static Map<String, String> paramsOf(String cursor) {
        Map<String, String> params = new LinkedHashMap<>();
        if (cursor == null || cursor.isBlank()) {
            return params;
        }
        for (String pair : cursor.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String name = pair.substring(0, eq);
                if (name.equals("after") || name.equals("limit")) {
                    params.put(name, URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
                }
            }
        }
        return params;
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
