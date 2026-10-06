package com.jaeychoi.omnime.domain.user.account;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 아직 소속이 남아 있어 탈퇴할 수 없다(409). 막는 것들을 함께 싣는다 — 화면이 무엇을 정리해야 하는지 보여 준다. */
public class WithdrawalBlockedException extends DomainException {

    private final transient List<WithdrawalBlock> blocks;

    public WithdrawalBlockedException(UUID userId, List<WithdrawalBlock> blocks) {
        super("user " + userId + " cannot withdraw while still in " + blocks.size() + " group(s)");
        this.blocks = List.copyOf(blocks);
    }

    public List<WithdrawalBlock> blocks() {
        return blocks;
    }
}
