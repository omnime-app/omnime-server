package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Instant;

/**
 * 회원이 가입·연결에 쓴 소셜 신원 하나. 상세에서만 제공자별로 펼친다 — CS가 "어느 계정으로
 * 가입했나"를 묻는 자리가 상세다.
 */
public record AdminUserIdentity(String provider, String maskedEmail, Instant connectedAt) {}
