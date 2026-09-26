package com.jaeychoi.omnime.infrastructure.integration.band;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** 밴드 표기를 걷고 사람이 읽는 글자만 남긴다. 이름·해시태그는 남기고 첨부 표시는 뺀다. */
class BandPostTextTest {

    @Test
    void keepsTheNameAndHashtagInsideReferAndHashtagTags() {
        assertThat(BandPostText.clean(
                        "<band:refer user_key=\"abcde\">민수</band:refer> 님 내일 3시 <band:hashtag>#상담</band:hashtag>"))
                .isEqualTo("민수 님 내일 3시 #상담");
    }

    /** 문서: HTML 태그는 (해당하면) 이스케이프돼 온다. 풀고 나서 걷는다. */
    @Test
    void unescapesBeforeStrippingTags() {
        assertThat(BandPostText.clean("&lt;band:refer user_key=&quot;a&quot;&gt;지수&lt;/band:refer&gt; 5 &amp; 6일"))
                .isEqualTo("지수 5 & 6일");
    }

    @Test
    void dropsAttachmentsEntirely() {
        assertThat(BandPostText.clean("안내문 <band:attachment type=\"file\" id=\"1\"/> 확인해 주세요"))
                .isEqualTo("안내문  확인해 주세요");
        assertThat(BandPostText.clean("<band:attachment type=\"photo\">사진</band:attachment>10월 3일 운동회"))
                .isEqualTo("10월 3일 운동회");
    }

    /** 모르는 밴드 태그는 껍데기만 걷는다. 태그 때문에 글이 사라지지 않게. */
    @Test
    void stripsUnknownBandTagsButKeepsTheirText() {
        assertThat(BandPostText.clean("<band:mention>모두</band:mention> 모여요")).isEqualTo("모두 모여요");
    }

    @Test
    void leavesOtherAngleBracketsAlone() {
        assertThat(BandPostText.clean("점수 <80 이면 재시험")).isEqualTo("점수 <80 이면 재시험");
    }

    @Test
    void turnsAMissingBodyIntoEmptyText() {
        assertThat(BandPostText.clean(null)).isEmpty();
    }
}
