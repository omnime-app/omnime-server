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

    /** 일정 이름 뒤의 이/가도 같은 규칙이다 — "‘보고서’이"처럼 한쪽으로 굳히면 절반이 틀린 말이 된다. */
    @Test
    void picksTheSubjectParticleAfterTheQuotes() {
        assertThat(new QuotedTitle("프로젝트 회의").quotedWithSubjectParticle()).isEqualTo("‘프로젝트 회의’가");
        assertThat(new QuotedTitle("팀 창립일").quotedWithSubjectParticle()).isEqualTo("‘팀 창립일’이");
        assertThat(new QuotedTitle("2026 동기 3").quotedWithSubjectParticle()).isEqualTo("‘2026 동기 3’이");
        assertThat(new QuotedTitle("Omnime").quoted()).isEqualTo("‘Omnime’");
    }

    /** 장소는 따옴표로 감싸고, 닫는 따옴표 뒤의 로/으로는 장소 이름의 끝소리를 따른다. */
    @Test
    void picksTheDirectionParticleAfterTheQuotes() {
        assertThat(new QuotedTitle("회의실 B").quotedWithDirectionParticle()).isEqualTo("‘회의실 B’로");
        assertThat(new QuotedTitle("강당").quotedWithDirectionParticle()).isEqualTo("‘강당’으로");
        assertThat(new QuotedTitle("2층 휴게실").quotedWithDirectionParticle()).isEqualTo("‘2층 휴게실’로");
        assertThat(new QuotedTitle("회의실 3").quotedWithDirectionParticle()).isEqualTo("‘회의실 3’으로");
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
        assertThat(new QuotedTitle("하루 종일").withDirectionParticle()).isEqualTo("하루 종일로");
    }

    /** 시각 글의 로/으로는 읽은 소리의 끝을 따른다 — 시는 받침이 없고, 분은 ㄴ, 일은 ㄹ이다. */
    @Test
    void picksTheDirectionParticleAfterASpokenTime() {
        assertThat(new QuotedTitle("오후 3시~5시").withDirectionParticle()).isEqualTo("오후 3시~5시로");
        assertThat(new QuotedTitle("오후 3시~5시 30분").withDirectionParticle()).isEqualTo("오후 3시~5시 30분으로");
        assertThat(new QuotedTitle("오전 11시~오후 12시").withDirectionParticle()).isEqualTo("오전 11시~오후 12시로");
        assertThat(new QuotedTitle("10월 16일~18일").withDirectionParticle()).isEqualTo("10월 16일~18일로");
        assertThat(new QuotedTitle("10월 20일 오후 6시").withDirectionParticle()).isEqualTo("10월 20일 오후 6시로");
    }

    /** Omni 근무표 만들기의 "지훈은 카페팀에 없어요." · "어느 민지예요?" — 이름의 받침을 따른다. */
    @Test
    void picksTheTopicParticleAndThePoliteCopulaAfterAName() {
        assertThat(new QuotedTitle("지훈").withTopicParticle()).isEqualTo("지훈은");
        assertThat(new QuotedTitle("민지").withTopicParticle()).isEqualTo("민지는");
        assertThat(new QuotedTitle("민지·서연").withTopicParticle()).isEqualTo("민지·서연은");
        assertThat(new QuotedTitle("민지").withPoliteCopula()).isEqualTo("민지예요");
        assertThat(new QuotedTitle("지훈").withPoliteCopula()).isEqualTo("지훈이에요");
    }
}
