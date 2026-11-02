package com.jaeychoi.omnime.domain.admin.account;

import java.util.List;

import lombok.RequiredArgsConstructor;

/** 관리자 계정 목록(OWNER만) — 정지된 계정까지 전부, 해시 없이. */
@RequiredArgsConstructor
public class ListAdminAccounts {

    private final AdminAccounts accounts;

    public List<AdminAccount> list() {
        return accounts.list();
    }
}
