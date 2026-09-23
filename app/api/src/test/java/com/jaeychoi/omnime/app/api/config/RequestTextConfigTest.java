package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;

/** NUL 문자는 Postgres가 담지 못해 "충돌"(409)로 나갔다. 입구에서 400으로 막는다. */
class RequestTextConfigTest {

    private final RequestTextConfig config = new RequestTextConfig();

    record Body(String nickname) {}

    @Test
    void refusesNulInsideAJsonString() {
        ObjectMapper mapper = mapper();

        assertThatThrownBy(() -> mapper.readValue("{\"nickname\":\"a\\u0000b\"}", Body.class))
                .isInstanceOf(InvalidFormatException.class);
    }

    @Test
    void readsOrdinaryTextAsBefore() throws Exception {
        assertThat(mapper().readValue("{\"nickname\":\"경계 🙂\"}", Body.class).nickname())
                .isEqualTo("경계 🙂");
    }

    @Test
    void refusesNulInAQueryParameter() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/schedules/search");
        request.addParameter("q", "a\u0000b");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        config.rejectNulParameters().getFilter().doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void passesOrdinaryParametersOn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/schedules/search");
        request.addParameter("q", "' OR 1=1 --");
        MockFilterChain chain = new MockFilterChain();

        config.rejectNulParameters().getFilter().doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    private ObjectMapper mapper() {
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        config.rejectNulCharacters().customize(builder);
        return builder.build();
    }
}
