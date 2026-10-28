package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.jaeychoi.omnime.domain.support.SupportSettings;
import com.jaeychoi.omnime.domain.support.reply.GuardSettings;

/**
 * 문의·신고 운영 설정({@code support}).
 *
 * @param enabled 끄면 접수는 그대로 되고 건만 만들지 않는다
 * @param inquiryDailyLimit 한 사람이 하루에 에이전트에게 맡길 수 있는 문의 수
 * @param guard 사용자에게 가는 글의 나가는 문 검사
 */
@ConfigurationProperties(prefix = "support")
public record SupportProperties(boolean enabled, int inquiryDailyLimit, Guard guard) {

    /**
     * @param promptCanary 지시문 끝에 붙이는 뜻 없는 글자(비밀값). 사용자 글에 나오면 지시문이 샌 것이다
     * @param vendorWords 사용자 글에 나오면 안 되는 모델·업체 이름
     * @param allowedHosts 사용자 글에 실어도 되는 주소의 호스트
     */
    public record Guard(String promptCanary, List<String> vendorWords, List<String> allowedHosts) {}

    SupportSettings toSettings() {
        return new SupportSettings(enabled, inquiryDailyLimit);
    }

    GuardSettings toGuardSettings() {
        return new GuardSettings(
                guard.promptCanary(),
                Set.copyOf(guard.vendorWords() == null ? List.of() : guard.vendorWords()),
                Set.copyOf(guard.allowedHosts() == null ? List.of() : guard.allowedHosts()));
    }
}
