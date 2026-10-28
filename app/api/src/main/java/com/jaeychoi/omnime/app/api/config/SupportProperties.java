package com.jaeychoi.omnime.app.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.support.SupportSettings;

/**
 * 문의·신고 운영 설정({@code support}).
 *
 * @param enabled 끄면 접수는 그대로 되고 건만 만들지 않는다
 * @param inquiryDailyLimit 한 사람이 하루에 에이전트에게 맡길 수 있는 문의 수
 */
@ConfigurationProperties(prefix = "support")
public record SupportProperties(boolean enabled, int inquiryDailyLimit) {

    SupportSettings toSettings() {
        return new SupportSettings(enabled, inquiryDailyLimit);
    }
}
