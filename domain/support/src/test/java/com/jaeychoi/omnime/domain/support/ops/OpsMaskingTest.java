package com.jaeychoi.omnime.domain.support.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 운영 채널은 바깥 서비스다. 판단에 필요한 만큼만 남긴다. */
class OpsMaskingTest {

    @Test
    void masksContactsAndTokensButKeepsTheMeaning() {
        String masked =
                OpsMasking.mask("연락은 minjun@example.com, 010-1234-5678 로 주세요. 토큰 aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");

        assertThat(masked)
                .contains("[이메일]")
                .contains("[전화번호]")
                .contains("[가림]")
                .doesNotContain("minjun")
                .doesNotContain("5678")
                .contains("연락은");
    }

    @Test
    void aliasesAUserByAShortPrefix() {
        UUID user = UUID.fromString("7f3a2c10-0000-7000-8000-000000000001");

        assertThat(OpsMasking.alias(user)).isEqualTo("u-7f3a2c");
    }
}
