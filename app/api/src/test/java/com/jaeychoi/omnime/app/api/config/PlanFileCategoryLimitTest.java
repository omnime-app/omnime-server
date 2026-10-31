package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import com.jaeychoi.omnime.domain.billing.PlanCatalog;
import com.jaeychoi.omnime.domain.billing.PlanId;
import com.jaeychoi.omnime.domain.category.CreateCategory;

/**
 * 일정 종류 한도는 실제 {@code application-plan.yml}에서 온다. 무료 10 · Plus 200(2026-10-31 사용자)이고, 지금 회원에게 근무를
 * 하나 넣는 마이그레이션과 같은 배포라 7개를 가진 무료 사용자가 8개가 돼도 한도 안이다. Plus 한도는 자리 번호 수(DB 0~255,
 * {@link CreateCategory#MAX_SORT_SLOTS})를 넘지 못한다 — 넘으면 한도 안인데 자리가 없어 막힌다.
 */
class PlanFileCategoryLimitTest {

    @Test
    void theFreePlanHoldsTenCategoriesAndPlusTwoHundred() throws IOException {
        PlanCatalog catalog = planFile().toCatalog();

        assertThat(catalog.limitsOf(PlanId.FREE).maxCategories()).isEqualTo(10);
        assertThat(catalog.limitsOf(PlanId.PLUS).maxCategories()).isEqualTo(200);
    }

    @Test
    void everyPlanFitsInsideTheSortSlots() throws IOException {
        PlanCatalog catalog = planFile().toCatalog();

        for (PlanId plan : PlanId.values()) {
            assertThat(catalog.limitsOf(plan).maxCategories())
                    .as(plan.name())
                    .isLessThanOrEqualTo(CreateCategory.MAX_SORT_SLOTS);
        }
    }

    private static PlanProperties planFile() throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        new YamlPropertySourceLoader()
                .load("plan", new ClassPathResource("config/application-plan.yml"))
                .forEach(environment.getPropertySources()::addLast);
        return Binder.get(environment).bind("plans", PlanProperties.class).get();
    }
}
