package com.jaeychoi.omnime.domain.user;

/**
 * 소셜 제공자가 서명한 id_token을 검증해 얻은 신원.
 *
 * <p>{@code subject}는 제공자 안에서만 유일하다. 계정을 식별하는 키는 {@code (provider, subject)}
 * 쌍이다. {@code email}은 제공자가 주지 않을 수 있고(네이버는 profile 스코프만 요구),
 * Apple은 프라이빗 릴레이 주소를 줄 수 있으므로 계정 병합의 근거로 쓰지 않는다.
 */
public record VerifiedIdentity(SocialProvider provider, String subject, String email, boolean emailVerified) {}
