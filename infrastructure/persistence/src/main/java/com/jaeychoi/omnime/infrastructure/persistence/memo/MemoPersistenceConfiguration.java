package com.jaeychoi.omnime.infrastructure.persistence.memo;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.memo.MemoRepository;

/** {@code domain:memo}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class MemoPersistenceConfiguration {

    /** 개수를 세는 것과 메모를 넣는 것을 한 트랜잭션에 묶어야 해서 {@link TransactionTemplate}를 받는다. */
    @Bean
    MemoRepository memoRepository(MemoJpaRepository memos, TransactionTemplate transactionTemplate) {
        return new JpaMemoRepository(memos, transactionTemplate);
    }
}
