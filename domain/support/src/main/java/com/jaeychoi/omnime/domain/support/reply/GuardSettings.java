package com.jaeychoi.omnime.domain.support.reply;

import java.util.Objects;
import java.util.Set;

/**
 * 나가는 문 검사의 설정 값. 저장소의 지시문 파일이 아니라 설정·비밀값에서 온다 — 카나리아가 저장소에 있으면 카나리아가 아니다.
 *
 * @param canary 지시문 끝에 붙여 두는 뜻 없는 글자. 사용자 글에 나오면 지시문이 샌 것이다. 비우면 검사하지 않는다
 * @param vendorWords 모델·업체 이름(대소문자 무시)
 * @param allowedHosts 사용자 글에 실어도 되는 주소의 호스트(우리 공개 도메인·앱 스토어)
 */
public record GuardSettings(String canary, Set<String> vendorWords, Set<String> allowedHosts) {
    public GuardSettings {
        canary = canary == null ? "" : canary.strip();
        vendorWords = Set.copyOf(Objects.requireNonNull(vendorWords, "vendorWords"));
        allowedHosts = Set.copyOf(Objects.requireNonNull(allowedHosts, "allowedHosts"));
    }
}
