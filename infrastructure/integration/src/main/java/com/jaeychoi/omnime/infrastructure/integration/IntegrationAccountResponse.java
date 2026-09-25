package com.jaeychoi.omnime.infrastructure.integration;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 제공자의 "내 정보" 응답. Webex는 {@code id} / {@code emails[]}를, OIDC userinfo를 쓰는 제공자는
 * {@code sub} / {@code email}을, Slack {@code auth.test}는 {@code user_id}를, Discord
 * {@code /users/@me}는 {@code id} / {@code global_name} / {@code username}을 준다. 모두 받아 두면
 * 제공자를 늘릴 때 어댑터 클래스를 더하지 않아도 된다.
 *
 * <p>Slack은 이메일을 주지 않고 Discord는 {@code email} 스코프를 따로 받아야 준다. 계정을 특정하는
 * 것은 id이므로 그것만 있으면 연동은 성립한다. 이메일을 받으려고 스코프를 더 요구하지 않는다 —
 * 동의 화면만 넓어지고 얻는 것이 없다.
 *
 * <p>Slack에서는 {@code team_id}를 계정 식별자에 함께 넣는다. 토큰이 워크스페이스 하나에만 통하므로
 * 같은 사람의 다른 워크스페이스는 다른 연동이어야 하고, {@code user_id}만 쓰면 두 번째 워크스페이스가
 * 첫 번째를 덮어쓴다.
 *
 * <p>Discord도 봇이 서버마다 따로 들어가므로 연동이 서버 단위여야 하지만, 어느 서버인지는 이 응답이
 * 아니라 토큰 응답이 알려 준다({@code guild}). 그래서 그 조합은 여기가 아니라
 * {@code IntegrationIdentity.installedInto}가 만들고, 이 클래스가 주는 계정 신원은 설치 대상을 말해
 * 주지 않는 제공자와 Discord가 그것을 주지 않은 경우의 바탕이 된다.
 *
 * <p>밴드는 응답을 {@code {"result_code": 1, "result_data": {"user_key": …, "name": …}}}로 감싸 보낸다. 토큰이 그 사람이
 * 가입한 밴드 전부에 통하므로 연동은 사람 단위이고, {@code user_key}가 그 신원이다. {@code result_code}가 1이 아니면
 * HTTP 200이어도 실패다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record IntegrationAccountResponse(
        Boolean ok,
        String error,
        String id,
        String sub,
        String email,
        String team,
        String username,
        @JsonProperty("global_name") String globalName,
        @JsonProperty("user_id") String userId,
        @JsonProperty("team_id") String teamId,
        @JsonProperty("emails") List<String> emails,
        @JsonProperty("result_code") Integer resultCode,
        @JsonProperty("result_data") BandProfile resultData) {

    /** 밴드 {@code GET /v2/profile}의 {@code result_data}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record BandProfile(@JsonProperty("user_key") String userKey, String name) {}

    String subject() {
        if (notBlank(id)) {
            return id;
        }
        if (notBlank(sub)) {
            return sub;
        }
        if (resultData != null && notBlank(resultData.userKey())) {
            return resultData.userKey();
        }
        // 워크스페이스와 그 안의 사용자가 함께 있어야 이 설치를 특정할 수 있다.
        return notBlank(teamId) && notBlank(userId) ? teamId + ":" + userId : userId;
    }

    /**
     * 사용자가 목록에서 이 연동을 알아볼 이름. Slack은 워크스페이스 이름을 {@code team}으로, Discord는
     * 표시 이름을 {@code global_name}(설정하지 않았으면 없음)과 {@code username}으로 준다. 주지 않는
     * 제공자는 비어 있고, 그러면 앱이 제공자 이름만 보여준다.
     *
     * <p>한 사용자가 같은 제공자를 여럿 붙일 수 있으므로 이 이름이 없으면 목록에 제공자 이름만 여러 줄
     * 뜨고 어느 것인지 구분할 수 없다. 설치 대상을 아는 제공자(Discord)에서는 이 이름 대신 그 공간의
     * 이름이 쓰인다 — 붙어 있는 것은 사람이 아니라 서버다.
     */
    String label() {
        if (notBlank(team)) {
            return team;
        }
        if (notBlank(globalName)) {
            return globalName;
        }
        if (notBlank(username)) {
            return username;
        }
        return resultData != null && notBlank(resultData.name()) ? resultData.name() : null;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * Slack은 실패도 HTTP 200으로 답하고 {@code ok=false}에만 싣는다. 밴드는 {@code result_code}가 1이 아니면 실패다. 둘 다
     * 주지 않는 제공자는 실패가 아니다.
     */
    boolean isFailure() {
        return Boolean.FALSE.equals(ok) || (resultCode != null && resultCode != 1);
    }

    /** 실패 이유. Slack은 {@code error}, 밴드는 {@code result_code}로 말한다. */
    @Override
    public String error() {
        if (notBlank(error)) {
            return error;
        }
        return resultCode != null && resultCode != 1 ? "result_code " + resultCode : null;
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
