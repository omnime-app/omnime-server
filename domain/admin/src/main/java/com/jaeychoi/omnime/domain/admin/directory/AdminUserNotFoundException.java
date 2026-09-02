package com.jaeychoi.omnime.domain.admin.directory;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 그런 회원이 없다. 탈퇴한 회원도 여기로 온다 — 행이 통째로 지워지므로 "있었지만 나갔다"와 "처음부터
 * 없었다"가 구분되지 않고, 콘솔이 그 둘을 갈라 보여 줄 이유도 없다.
 */
public class AdminUserNotFoundException extends DomainException {

    public AdminUserNotFoundException(UUID userId) {
        super("admin user not found: " + userId);
    }
}
