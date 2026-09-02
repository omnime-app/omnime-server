package com.jaeychoi.omnime.domain.admin;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이 요청을 보낸 관리자가 <b>지금</b> 이 일을 할 수 있는지 본다.
 *
 * <p><b>토큰의 등급을 그대로 믿지 않는다.</b> 관리자 토큰 수명이 8시간이라, 정지시키거나 강등한
 * 관리자가 최대 8시간 동안 그대로 들어온다. 지표를 보는 것은 그 시간을 감수할 수 있지만 <b>남의
 * 개인정보를 여는 경로에서는 아니다</b> — 그래서 요청마다 계정을 다시 읽는다.
 *
 * <p>비용은 요청당 조회 하나다. 열람이 사람이 손으로 누르는 속도로 일어나는 화면이라 이 비용은
 * 문제가 되지 않고, 문제가 되는 쪽은 8시간 동안 열려 있는 문이다.
 *
 * <p><b>등급을 명시적으로 요구한다.</b> "아무것도 요구하지 않음"과 "읽기는 누구나"가 코드에서 같아
 * 보이면, 등급을 늘리는 날 요구를 붙이지 않은 자리를 빠뜨린다.
 */
@RequiredArgsConstructor
public class AuthorizeAdminAccess {

    private final AdminRepository admins;

    public Admin require(UUID adminId, AdminRole minimum) {
        Admin admin = admins.findById(adminId).orElseThrow(() -> new AdminAccessDeniedException("account is gone"));
        if (!admin.isActive()) {
            throw new AdminAccessDeniedException("account is suspended");
        }
        if (!admin.role().satisfies(minimum)) {
            throw new AdminAccessDeniedException("role " + admin.role() + " is below " + minimum);
        }
        return admin;
    }
}
