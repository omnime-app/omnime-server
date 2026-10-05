package com.jaeychoi.omnime.infrastructure.integration.band;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.poll.PolledPost;
import com.jaeychoi.omnime.domain.integration.poll.PolledPostPage;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostsThrottledException;
import com.jaeychoi.omnime.domain.integration.poll.RoomPostsUnavailableException;

/**
 * 밴드 글 목록과의 계약. 문서에 있는 파라미터만 보내는지, 다음 쪽을 문서대로 부르는지, 어떤 결과 코드를 재연결·물러서기·
 * 일시 실패로 읽는지, 그리고 토큰이 오류 메시지로 새지 않는지를 고정한다.
 */
class HttpBandPostReaderTest {

    private static final String POSTS = "https://openapi.band.us/v2/band/posts";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpBandPostReader reader =
            new HttpBandPostReader(builder.build(), new BandPostsProperties(null, null), "access_token");

    /** 문서의 응답 예 그대로다. 사진·댓글은 받아도 버리고, 본문의 밴드 태그는 글자만 남긴다. */
    @Test
    void readsTheFirstPageWithTheDocumentedParametersOnly() {
        server.expect(requestTo(POSTS + "?band_key=AAAbBbMeQkvW5o6G7uFm9kVh&locale=ko_KR&access_token=band-access-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(
                        """
                        {
                          "result_code": 1,
                          "result_data": {
                            "paging": {
                              "previous_params": null,
                              "next_params": {
                                "after": "AABsFASmeIbSAib8KSzihCBC",
                                "limit": "20",
                                "band_key": "AAAbBbMeQkvW5o6G7uFm9kVh",
                                "access_token": "band-access-1"
                              }
                            },
                            "items": [{
                              "content": "내일 3시 <band:refer user_no=\\"\\">Jordan</band:refer>   <band:hashtag>#회의</band:hashtag>",
                              "post_key": "AABhEEQG08e1Fc227z2fRCwv",
                              "created_at": 1444288237000,
                              "photos": [{ "width": 640, "height": 480, "url": "http://example.com/a.jpg" }],
                              "comment_count": 7,
                              "author": { "name": "Charley Lee" }
                            }]
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        PolledPostPage page = reader.read(connection(), "AAAbBbMeQkvW5o6G7uFm9kVh", null);

        server.verify();
        assertThat(page.posts())
                .containsExactly(new PolledPost(
                        "AABhEEQG08e1Fc227z2fRCwv", "내일 3시 Jordan   #회의", Instant.ofEpochMilli(1444288237000L)));
        assertThat(page.hasNext()).isTrue();
    }

    /** 다음 쪽은 {@code next_params}의 after·limit을 붙여 부른다. 거기 실려 온 토큰·band_key가 아니라 우리 것을 쓴다. */
    @Test
    void followsTheNextParamsForTheNextPage() {
        server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                .andRespond(withSuccess(
                        """
                        {"result_code":1,"result_data":{"paging":{"next_params":{"after":"AAB+x/y=","limit":"20",
                         "band_key":"someone-else","access_token":"someone-elses-token"}},"items":[]}}
                        """,
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(POSTS
                        + "?band_key=band-1&locale=ko_KR&after=AAB%2Bx%2Fy%3D&limit=20&access_token=band-access-1"))
                .andRespond(withSuccess(
                        "{\"result_code\":1,\"result_data\":{\"paging\":{\"next_params\":null},\"items\":[]}}",
                        MediaType.APPLICATION_JSON));

        PolledPostPage first = reader.read(connection(), "band-1", null);
        PolledPostPage second = reader.read(connection(), "band-1", first.nextCursor());

        server.verify();
        assertThat(second.hasNext()).isFalse();
    }

    /** 문서: 10401은 "access token이 없거나 만료". 다시 연결해야 한다. */
    @Test
    void readsResultCode10401AsARejectedToken() {
        server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                .andRespond(withSuccess("{\"result_code\":10401,\"result_data\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.read(connection(), "band-1", null))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    @Test
    void readsTheQuotaCodesAsThrottling() {
        for (int code : new int[] {1001, 1002, 1003}) {
            server.reset();
            server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                    .andRespond(withSuccess(
                            "{\"result_code\":" + code + ",\"result_data\":{}}", MediaType.APPLICATION_JSON));

            assertThatThrownBy(() -> reader.read(connection(), "band-1", null))
                    .as("result_code %d", code)
                    .isInstanceOf(RoomPostsThrottledException.class);
        }
    }

    /** 그 밖의 코드(권한 없음 60xxx 등)와 5xx는 이번에만 못 읽은 것이다. 연동을 내리지 않는다. */
    @Test
    void readsOtherFailuresAsTransient() {
        server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                .andRespond(withSuccess("{\"result_code\":60102,\"result_data\":{}}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> reader.read(connection(), "band-1", null))
                .isExactlyInstanceOf(RoomPostsUnavailableException.class)
                .hasMessageContaining("60102");

        server.reset();
        server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> reader.read(connection(), "band-1", null))
                .isExactlyInstanceOf(RoomPostsUnavailableException.class);
    }

    @Test
    void hidesTheTokenWhenTheEndpointCannotBeReached() {
        server.expect(requestTo(POSTS + "?band_key=band-1&locale=ko_KR&access_token=band-access-1"))
                .andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> reader.read(connection(), "band-1", null))
                .isInstanceOf(RoomPostsUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining("band-access-1");
    }

    private static IntegrationConnection connection() {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "naver-band",
                "band-user-1",
                null,
                "밴드사용자",
                IntegrationConnectionStatus.CONNECTED,
                "band-access-1",
                "band-refresh-1",
                Instant.now().plus(Duration.ofDays(3650)),
                null,
                Instant.now(),
                null,
                null,
                null);
    }
}
