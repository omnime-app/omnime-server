package com.jaeychoi.omnime.app.api.config;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.module.SimpleModule;

/**
 * 요청 글에 NUL 문자({@code \u0000})를 받지 않는다.
 *
 * <p>Postgres의 텍스트 칸은 NUL을 담지 못해 쓰기를 거절하고, 그 거절은 무결성 오류 처리기를 지나 "충돌"(409)로
 * 나갔다 — 닉네임·카테고리 이름에 NUL 하나를 섞으면 409였다(2026-09-23 경계값 시험). 입력이 틀린 것이므로
 * 400이 맞고, 칸마다 막지 않고 <b>들어오는 입구 두 곳</b>(JSON 본문의 문자열, 쿼리 파라미터)에서 한 번에 막는다.
 */
@Configuration
public class RequestTextConfig {

    private static final char NUL = '\u0000';

    /** JSON 본문의 모든 문자열. 걸리면 본문을 못 읽은 것과 같은 400이다. */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer rejectNulCharacters() {
        SimpleModule module = new SimpleModule("reject-nul-characters");
        module.addDeserializer(String.class, new NulRejectingStringDeserializer());
        return builder -> builder.modulesToInstall(module);
    }

    /** 쿼리 파라미터. 검색어에 섞이면 조회 질의가 DB에서 깨진다. 인증보다 먼저 막는다. */
    @Bean
    FilterRegistrationBean<OncePerRequestFilter> rejectNulParameters() {
        FilterRegistrationBean<OncePerRequestFilter> registration =
                new FilterRegistrationBean<>(new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(
                            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                            throws ServletException, IOException {
                        if (hasNul(request.getParameterMap())) {
                            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                            response.setContentType("application/json");
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter()
                                    .write("{\"timestamp\":\"" + Instant.now()
                                            + "\",\"status\":400,\"error\":\"Bad Request\","
                                            + "\"message\":\"Request parameters must not contain NUL characters\"}");
                            return;
                        }
                        chain.doFilter(request, response);
                    }
                });
        registration.setOrder(SecurityProperties.DEFAULT_FILTER_ORDER - 1);
        return registration;
    }

    private static boolean hasNul(Map<String, String[]> parameters) {
        for (Map.Entry<String, String[]> entry : parameters.entrySet()) {
            if (entry.getKey().indexOf(NUL) >= 0) {
                return true;
            }
            for (String value : entry.getValue()) {
                if (value != null && value.indexOf(NUL) >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    static final class NulRejectingStringDeserializer extends StdScalarDeserializer<String> {

        NulRejectingStringDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            String value = StringDeserializer.instance.deserialize(parser, context);
            if (value != null && value.indexOf(NUL) >= 0) {
                throw InvalidFormatException.from(parser, "NUL characters are not allowed", value, String.class);
            }
            return value;
        }
    }
}
