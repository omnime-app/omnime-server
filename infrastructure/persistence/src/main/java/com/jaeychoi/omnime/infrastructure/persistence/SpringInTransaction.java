package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.function.Supplier;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.support.common.InTransaction;

/** {@link InTransaction}을 스프링 트랜잭션에 건다. 이미 트랜잭션 안이면 합류한다(기본 전파 {@code REQUIRED}). */
final class SpringInTransaction implements InTransaction {

    private final TransactionTemplate transactions;

    SpringInTransaction(PlatformTransactionManager transactionManager) {
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public <T> T call(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }
}
