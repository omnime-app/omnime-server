package com.jaeychoi.omnime.domain.user.account;

import java.util.UUID;

/**
 * 탈퇴를 막는 소속 하나 — 지금은 모임이다. {@code domain:user}는 모임을 모르므로 화면이 안내에 쓰는 칸만 글자로 받는다.
 *
 * @param groupId 소속의 id(모임 id)
 * @param name 소속의 이름. 사용자가 쓴 글이라 로그에 남기지 않는다
 * @param role 그 안에서의 자리({@code OWNER}·{@code MEMBER})
 * @param status 소속의 상태({@code ACTIVE}·{@code ARCHIVED})
 * @param memberCount 그 소속의 사람 수(본인 포함)
 */
public record WithdrawalBlock(UUID groupId, String name, String role, String status, int memberCount) {

    /** 이름을 찍지 않는다. */
    @Override
    public String toString() {
        return "WithdrawalBlock[groupId=" + groupId + ", role=" + role + ", status=" + status + "]";
    }
}
