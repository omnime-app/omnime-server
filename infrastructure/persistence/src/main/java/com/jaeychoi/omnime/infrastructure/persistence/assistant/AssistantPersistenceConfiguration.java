package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.action.PendingActionStore;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;
import com.jaeychoi.omnime.domain.assistant.conversation.ConversationStore;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.interpretation.job.JobAnswers;

/** 에이전트 대화와 참조 표, 요청마다의 말 답, 확인을 기다리는 일, 턴 기록을 배선한다. */
@Configuration
class AssistantPersistenceConfiguration {

    @Bean
    ConversationStore conversationStore(
            AiConversationJpaRepository conversations,
            AiConversationMessageJpaRepository messages,
            AiPendingActionJpaRepository pendingActions,
            ObjectMapper json,
            PlatformTransactionManager transactionManager) {
        return new JpaConversationStore(
                conversations, messages, pendingActions, json, new TransactionTemplate(transactionManager));
    }

    @Bean
    ConversationRefs conversationRefs(JdbcTemplate jdbc) {
        return new JdbcConversationRefs(jdbc);
    }

    @Bean
    JobAnswers jobAnswers(InterpretationJobAnswerJpaRepository answers, JdbcTemplate jdbc) {
        return new JpaJobAnswers(answers, jdbc);
    }

    @Bean
    PendingActionStore pendingActionStore(AiPendingActionJpaRepository actions, ObjectMapper json) {
        return new JpaPendingActionStore(actions, json);
    }

    @Bean
    AgentTurnStore agentTurnStore(NamedParameterJdbcTemplate jdbc) {
        return new JdbcAgentTurnStore(jdbc);
    }
}
