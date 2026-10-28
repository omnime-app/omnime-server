package com.jaeychoi.omnime.domain.support.reply;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.jaeychoi.omnime.domain.support.CaseTopic;
import com.jaeychoi.omnime.domain.support.ReportAction;

/** 정해 둔 말도 같은 틀과 같은 문을 지난다. 기본 말이 막히면 막힌 답을 갈음할 말이 없다. */
class ReplyTemplatesTest {

    private final ReplyTemplates templates = new ReplyTemplates();
    private final ReplyGuard guard =
            new ReplyGuard(new GuardSettings("canary", Set.of("OpenAI"), Set.of("omnime.app")), userId -> Set.of());

    @ParameterizedTest
    @EnumSource(CaseTopic.class)
    void everyDismissalFitsTheFrameAndPassesTheGuard(CaseTopic topic) {
        String text = templates.dismiss(topic);

        assertThat(text).startsWith(ReplyFrame.HELLO).endsWith("노력하겠습니다.").doesNotContain("?");
        assertThat(guard.check(text, UUID.randomUUID()).hits()).isEmpty();
    }

    @Test
    void everyReporterMessagePassesTheGuardAndNamesNoAction() {
        for (String text : new String[] {
            templates.reporterOnConfirm(ReportAction.SUSPEND_USER),
            templates.reporterOnConfirm(ReportAction.HIDE_TEAM),
            templates.reporterOnDismiss(),
            templates.reporterProgress(),
            templates.inquiryProgress(),
            templates.othersData()
        }) {
            assertThat(guard.check(text, UUID.randomUUID()).hits()).isEmpty();
            assertThat(text).doesNotContain("정지").doesNotContain("숨김").doesNotContain("숨겼");
        }
    }

    @Test
    void neverSaysWhetherAnotherMemberExists() {
        assertThat(templates.othersData()).contains("어떤 경우에도 알려 드릴 수 없습니다");
    }
}
