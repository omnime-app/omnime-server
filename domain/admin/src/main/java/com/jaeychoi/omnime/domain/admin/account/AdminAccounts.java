package com.jaeychoi.omnime.domain.admin.account;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;

/**
 * 관리자 계정 화면의 저장소. 읽기는 해시 없는 {@link AdminAccount}만 낸다.
 *
 * <p><b>쓰기는 {@link #lock()} 뒤에만 한다.</b> "마지막 OWNER를 없애지 않는다"는 여러 행을 세야 답할 수 있는 규칙이라, 두 OWNER가 같은
 * 순간에 서로를 강등하면 둘 다 "OWNER가 하나 더 남는다"고 보고 통과해 OWNER가 0이 된다. 행 하나의 조건부 UPDATE로는 막을 수 없다 —
 * 그래서 계정 바꾸기 전체를 잠금 하나로 줄 세운다.
 */
public interface AdminAccounts {

    /**
     * 관리자 계정 바꾸기를 한 줄로 세운다. 트랜잭션 안에서만 부른다 — 트랜잭션이 끝날 때 풀린다. 밖에서 부르면 잠금이 바로 풀려
     * 아무것도 막지 못하므로 어댑터가 예외를 던진다.
     */
    void lock();

    /** 이메일 차례. */
    List<AdminAccount> list();

    /** 지금 저장된 값을 다시 읽는다 — 잠근 뒤 판단은 이 값으로 한다. */
    Optional<AdminAccount> find(UUID id);

    /** 정지되지 않은 OWNER의 수. */
    int countActiveOwners();

    /** 새 계정을 넣는다. 대소문자만 다른 같은 이메일이 이미 있으면 아무것도 넣지 않고 {@code false}. */
    boolean insert(Admin admin);

    void changeRole(UUID id, AdminRole role, Instant at);

    void changeStatus(UUID id, AdminStatus status, Instant at);
}
