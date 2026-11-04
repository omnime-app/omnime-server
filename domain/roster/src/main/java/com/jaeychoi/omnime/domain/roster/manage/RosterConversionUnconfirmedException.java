package com.jaeychoi.omnime.domain.roster.manage;

import java.util.List;

import com.jaeychoi.omnime.domain.roster.MemberAccounts;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 회원으로 전환하면 새로 생기는 조건 위반 수가 확인 창이 보여 준 수({@code seenViolations})와 다르다(409, 임시 멤버 서버 3). 앱이 묻는 것을
 * 믿지 않는다 — 잠근 근무표로 다시 세어 지금 어김을 함께 준다. 앱은 이 어김으로 확인 창을 다시 보이고 그 수로 다시 보낸다(게시 확인 수와 같은 꼴).
 */
public class RosterConversionUnconfirmedException extends DomainException {

    private final List<ConditionViolation> violations;
    private final MemberAccounts accounts;

    /** @param accounts 어김의 사람(근무 멤버 번호)을 응답에 회원 번호로 싣는 짝 — 전환한 뒤의 것 */
    public RosterConversionUnconfirmedException(List<ConditionViolation> violations, MemberAccounts accounts) {
        super("the conversion adds " + violations.size() + " unconfirmed condition violations");
        this.violations = List.copyOf(violations);
        this.accounts = accounts;
    }

    public List<ConditionViolation> violations() {
        return violations;
    }

    public MemberAccounts accounts() {
        return accounts;
    }
}
