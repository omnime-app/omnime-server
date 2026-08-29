package com.jaeychoi.omnime.infrastructure.security;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 제공자의 "내 정보" 응답. Webex는 {@code id} / {@code emails[]}를, OIDC userinfo를 쓰는 제공자는
 * {@code sub} / {@code email}을 준다. 둘 다 받아 두면 제공자를 늘릴 때 클래스를 더하지 않아도 된다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record IntegrationAccountResponse(String id, String sub, String email, @JsonProperty("emails") List<String> emails) {

    String subject() {
        return id != null && !id.isBlank() ? id : sub;
    }

    String primaryEmail() {
        if (email != null && !email.isBlank()) {
            return email;
        }
        return emails == null || emails.isEmpty() ? null : emails.getFirst();
    }

    boolean isUsable() {
        String subject = subject();
        return subject != null && !subject.isBlank();
    }
}
