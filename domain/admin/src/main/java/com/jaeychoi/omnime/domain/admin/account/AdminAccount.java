package com.jaeychoi.omnime.domain.admin.account;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;

/**
 * 콘솔의 관리자 계정 화면 한 줄. <b>비밀번호 해시가 없다</b> — {@link com.jaeychoi.omnime.domain.admin.Admin}을 그대로 내보내면 해시가
 * 응답에 실린다. 이 모양은 저장소가 해시 칸을 아예 읽지 않고 만든다.
 */
public record AdminAccount(
        UUID id, String email, AdminRole role, AdminStatus status, Instant lastSignedInAt, Instant createdAt) {

    /** 마지막 OWNER를 셀 때의 기준 — 정지된 OWNER는 아무것도 못 하므로 세지 않는다. */
    public boolean isActiveOwner() {
        return role == AdminRole.OWNER && status == AdminStatus.ACTIVE;
    }
}
