package com.jaeychoi.omnime.app.api.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 일정 공유 설정({@code schedule.sharing}). 한도 숫자는 여기가 아니라 요금제({@code application-plan.yml})에 있다.
 *
 * @param linkBaseUrl 초대 링크 주소의 앞부분. 뒤에 토큰이 붙는다
 * @param linkRetention 끝나거나 꺼진 링크를 지우기 전에 둘 기간
 */
@ConfigurationProperties(prefix = "schedule.sharing")
public record SharingProperties(String linkBaseUrl, Duration linkRetention) {

    public String urlOf(String token) {
        return linkBaseUrl + token;
    }
}
