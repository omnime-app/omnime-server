package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 사용자가 지은 이름에 붙는 을/를. 앱의 대화 줄과 같은 규칙이라야 알림과 대화가 같은 말을 한다. */
class QuotedTitleTest {

    @Test
    void picksTheParticleByTheFinalConsonant() {
        assertThat(new QuotedTitle("치과").withObjectParticle()).isEqualTo("‘치과’를");
        assertThat(new QuotedTitle("회식").withObjectParticle()).isEqualTo("‘회식’을");
        assertThat(new QuotedTitle("  팀 회의 ").withObjectParticle()).isEqualTo("‘팀 회의’를");
    }

    /** 괄호 덧말과 닫는 따옴표는 읽지 않는다. 숫자는 한자어로 읽은 소리의 받침이고, 영문은 받침 없는 것으로 읽는다. */
    @Test
    void readsWhatIsSpokenAtTheEnd() {
        assertThat(new QuotedTitle("회의(금)").withObjectParticle()).isEqualTo("‘회의(금)’를");
        assertThat(new QuotedTitle("점심 약속(월)").withObjectParticle()).isEqualTo("‘점심 약속(월)’을");
        assertThat(new QuotedTitle("스터디 3").withObjectParticle()).isEqualTo("‘스터디 3’을");
        assertThat(new QuotedTitle("스터디 2").withObjectParticle()).isEqualTo("‘스터디 2’를");
        assertThat(new QuotedTitle("Standup").withObjectParticle()).isEqualTo("‘Standup’를");
    }

    /** 모임 이름 뒤의 이/가도 같은 규칙이다 — "「스터디」이"처럼 한쪽으로 굳히면 절반이 틀린 말이 된다. */
    @Test
    void picksTheSubjectParticleInsideCornerBrackets() {
        assertThat(new QuotedTitle("제주 여행 모임").bracketedWithSubjectParticle()).isEqualTo("「제주 여행 모임」이");
        assertThat(new QuotedTitle("스터디").bracketedWithSubjectParticle()).isEqualTo("「스터디」가");
        assertThat(new QuotedTitle("2026 동기 3").bracketedWithSubjectParticle()).isEqualTo("「2026 동기 3」이");
        assertThat(new QuotedTitle("Omnime").bracketed()).isEqualTo("「Omnime」");
    }

    @Test
    void knowsWhenThereIsNoName() {
        assertThat(new QuotedTitle(null).isBlank()).isTrue();
        assertThat(new QuotedTitle("  ").isBlank()).isTrue();
        assertThat(new QuotedTitle("치과").isBlank()).isFalse();
    }

    @Test
    void picksTheDirectionParticleWithRieulTakingRo() {
        assertThat(new QuotedTitle("회의실 B").withDirectionParticle()).isEqualTo("회의실 B로");
        assertThat(new QuotedTitle("강당").withDirectionParticle()).isEqualTo("강당으로");
        assertThat(new QuotedTitle("10월 20일").withDirectionParticle()).isEqualTo("10월 20일로");
        assertThat(new QuotedTitle("15:00~17:00").withDirectionParticle()).isEqualTo("15:00~17:00으로");
        assertThat(new QuotedTitle("09:05").withDirectionParticle()).isEqualTo("09:05로");
        assertThat(new QuotedTitle("10:01").withDirectionParticle()).isEqualTo("10:01로");
        assertThat(new QuotedTitle("하루 종일").withDirectionParticle()).isEqualTo("하루 종일로");
    }
}
