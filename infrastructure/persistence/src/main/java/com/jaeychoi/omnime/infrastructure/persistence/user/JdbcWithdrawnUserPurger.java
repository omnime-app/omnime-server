package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.user.account.WithdrawnUserPurger;
import com.jaeychoi.omnime.infrastructure.persistence.schedule.WithdrawnOwnerTeamSchedules;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 보관 기간이 끝난 탈퇴 계정의 행을 지운다. 개인 일정·해석·자산·연동과, 연동에 매달린 받은 메시지·해석 잡은
 * 모두 사용자 행에 {@code ON DELETE CASCADE}로 이어져 있어 한 문장으로 함께 사라진다. <b>모임 일정은 남긴다</b> — 지우기 전에 넘기거나 지움
 * 표시하고 주인 칸을 비운다({@link WithdrawnOwnerTeamSchedules}, 재설계 PR-D). 남의 기록(투표를 만든 사람·초대 발급자·신청을 정한 사람 등)은
 * 외래 키가 비운다(SET NULL).
 *
 * <p>근무표의 근무 멤버는 사용자 행에 바로 매달려 있지 않다(회원 줄 {@code roster_member_accounts}만 매달려 있다) — 지우기 전에 회원 줄을
 * 거쳐 근무 멤버를 지워 칸·신청이 지금처럼 함께 사라지게 한다.
 *
 * <p>조건에 탈퇴 시각을 다시 건다. 그사이 복구된 계정은 {@code deleted_at}이 비어 0행이 된다.
 *
 * <p>근무 시간대({@code shift_types})는 종류에 매달린 줄이면 종류와 함께 사라진다. 떼어 둔 시간대(지움 표시, 소속 없음 — 종류를 지웠거나
 * 시간대를 지운 개인 근무의 복사값을 남긴 줄)는 사용자 행에 매달려 있지 않아, 지운 뒤에 <b>아무 근무도 가리키지 않는 떼어 둔 시간대를 모두</b>
 * 지운다 — 이 사람의 근무가 함께 지워져 그 시간대들이 남을 까닭이 없어지고, 앞서 다른 길(종류 성격 바꾸기·근무 아닌 종류로 옮기기)로 가리키는
 * 근무를 잃은 줄도 함께 치운다(재설계 PR-C에서 넘어온 것, PR-E). 시간대를 가리키는 것은 근무 곁 줄({@code schedule_shifts})이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcWithdrawnUserPurger implements WithdrawnUserPurger {

    private final JdbcTemplate jdbc;

    /** 한 트랜잭션이다 — 모임 일정을 남기는 일과 사용자 행 지우기가 함께 커밋되거나 함께 되돌아간다. */
    @Override
    public boolean purge(UUID userId, Instant withdrawnBefore) {
        TransactionTemplate transactions =
                new TransactionTemplate(new DataSourceTransactionManager(Objects.requireNonNull(jdbc.getDataSource())));
        return Boolean.TRUE.equals(transactions.execute(status -> purgeNow(userId, withdrawnBefore)));
    }

    private boolean purgeNow(UUID userId, Instant withdrawnBefore) {
        OffsetDateTime before = withdrawnBefore.atOffset(ZoneOffset.UTC);
        Boolean due = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM users WHERE id = ? AND deleted_at < ?)", Boolean.class, userId, before);
        if (!Boolean.TRUE.equals(due)) {
            return false;
        }
        // 모임 일정은 남긴다 — 넘기거나 지움 표시하고 주인 칸을 비운다(재설계 PR-D). 아래 근무 줄 지우기보다 먼저 — 남길 일정의 곁 줄은 남는다.
        WithdrawnOwnerTeamSchedules.release(new NamedParameterJdbcTemplate(jdbc), userId, Instant.now());
        // 그 사람 일정의 근무 줄을 먼저 지운다 — 일정·종류가 함께 지워질 때 근무 줄이 시간대 지우기를 막지 않게(시간대 외래 키는 RESTRICT,
        // 일정 CASCADE와 종류 → 시간대 CASCADE의 차례는 정해져 있지 않다).
        jdbc.update(
                "DELETE FROM schedule_shifts f USING schedules s WHERE s.id = f.schedule_id AND s.user_id = ?", userId);
        // 근무표의 그 사람(근무 멤버)을 지운다 — 근무 멤버는 회원 번호가 아니라 근무 멤버 번호로 칸·신청·포지션을 거느린다(근무표 임시 멤버
        // 서버 1). 사용자 행에는 회원 줄(roster_member_accounts)만 매달려 있어, 그것만 CASCADE로 사라지면 근무 멤버와 칸이 남는다. 회원 줄을
        // 거쳐 근무 멤버를 먼저 지워 지금처럼 칸·다듬기 칸·신청·포지션이 함께 사라지게 한다. 임시 멤버는 회원과 이어져 있지 않아 그대로다.
        jdbc.update(
                "DELETE FROM roster_members m USING roster_member_accounts a"
                        + " WHERE a.roster_id = m.roster_id AND a.member_id = m.member_id AND a.user_id = ?",
                userId);
        boolean purged = jdbc.update("DELETE FROM users WHERE id = ? AND deleted_at < ?", userId, before) > 0;
        if (purged) {
            // 소속도 근무도 없는 시간대는 누구의 것도 아니다 — 남기면 파기한 사람의 근무 값(이름·시각)이 고아로 남는다.
            jdbc.update("DELETE FROM shift_types t WHERE t.category_id IS NULL AND t.roster_id IS NULL"
                    + " AND NOT EXISTS (SELECT 1 FROM schedule_shifts f WHERE f.shift_type_id = t.id)");
        }
        return purged;
    }
}
