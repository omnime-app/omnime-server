package com.jaeychoi.omnime.infrastructure.markdown;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.commonmark.parser.Parser;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notice.NoticeBlock;
import com.jaeychoi.omnime.domain.notice.NoticeBlock.Divider;
import com.jaeychoi.omnime.domain.notice.NoticeBlock.Heading;
import com.jaeychoi.omnime.domain.notice.NoticeBlock.Image;
import com.jaeychoi.omnime.domain.notice.NoticeBlock.ItemList;
import com.jaeychoi.omnime.domain.notice.NoticeBlock.Paragraph;
import com.jaeychoi.omnime.domain.notice.NoticeImageSize;
import com.jaeychoi.omnime.domain.notice.NoticeSpan;

class CommonmarkNoticeBodyReaderTest {

    private static final String PHOTO = "https://cdn.test/public/notices/a.jpg";
    private static final Map<String, NoticeImageSize> SIZES = Map.of(PHOTO, new NoticeImageSize(1600, 900));

    private final CommonmarkNoticeBodyReader reader =
            new CommonmarkNoticeBodyReader(Parser.builder().build());

    @Test
    void readsEveryKindTheAdminEditorCanWrite() {
        String markdown =
                """
                ## 홈 화면 위젯

                **홈 화면을 길게 누른 뒤** + 버튼에서
                Omnime를 찾아 추가하세요.

                ![위젯 추가 화면](%s)

                ### 크기

                - 작게
                - 중간

                3. 셋째
                4. 넷째

                ---

                [자세히 보기](https://example.com/widget)
                """
                        .formatted(PHOTO);

        assertThat(reader.read(markdown, SIZES))
                .containsExactly(
                        new Heading(1, List.of(plain("홈 화면 위젯"))),
                        new Paragraph(List.of(
                                new NoticeSpan("홈 화면을 길게 누른 뒤", true, null), plain(" + 버튼에서\nOmnime를 찾아 추가하세요."))),
                        new Image(PHOTO, 1600, 900, "위젯 추가 화면"),
                        new Heading(2, List.of(plain("크기"))),
                        new ItemList(false, 1, List.of(new ItemList.Item(List.of(plain("작게"))), item("중간"))),
                        new ItemList(true, 3, List.of(item("셋째"), item("넷째"))),
                        new Divider(),
                        new Paragraph(List.of(new NoticeSpan("자세히 보기", false, "https://example.com/widget"))));
    }

    /** 지금까지의 공지는 평문이다. 줄 바꿈이 띄어쓰기로 바뀌면 그 글들이 한 덩어리로 붙는다. */
    @Test
    void anOldPlainNoticeKeepsItsLines() {
        assertThat(reader.read("점검 안내\n오늘 새벽 2시부터\n\n30분간 멈춰요.", Map.of()))
                .containsExactly(
                        new Paragraph(List.of(plain("점검 안내\n오늘 새벽 2시부터"))), new Paragraph(List.of(plain("30분간 멈춰요."))));
    }

    @Test
    void anImageInsideAParagraphBecomesItsOwnBlockAndAnEmptyAltIsNull() {
        assertThat(reader.read("앞 글 ![](%s) 뒤 글".formatted(PHOTO), SIZES))
                .containsExactly(
                        new Paragraph(List.of(plain("앞 글"))),
                        new Image(PHOTO, 1600, 900, null),
                        new Paragraph(List.of(plain("뒤 글"))));
    }

    @Test
    void anImageWithoutAKnownSizeIsLeftOut() {
        assertThat(reader.read("![x](https://elsewhere.example/a.png)", SIZES)).isEmpty();
    }

    @Test
    void onlyWebLinksAreTappable() {
        assertThat(reader.read("[열기](javascript:alert(1))", Map.of()))
                .containsExactly(new Paragraph(List.of(plain("열기"))));
    }

    /** 에디터가 만들 수 없는 글도 버리지 않는다. 말없이 사라지면 운영자는 앱에서 빠진 줄을 모른다. */
    @Test
    void syntaxOutsideTheEditorStaysAsText() {
        List<NoticeBlock> blocks = reader.read("```\ncode line\n```\n\n> 인용\n\n*기울임*", Map.of());

        assertThat(blocks)
                .containsExactly(
                        new Paragraph(List.of(plain("code line"))),
                        new Paragraph(List.of(plain("인용"))),
                        new Paragraph(List.of(plain("기울임"))));
    }

    @Test
    void aNestedListIsFlattenedIntoItsParentItem() {
        assertThat(reader.read("- 위\n  - 아래\n- 다음", Map.of()))
                .containsExactly(new ItemList(false, 1, List.of(item("위\n아래"), item("다음"))));
    }

    /** 관리자 에디터는 기호를 {@code \\~}·{@code &amp;}처럼 지켜 써서 저장한다. 앱에는 쓴 글자 그대로 가야 한다. */
    @Test
    void escapesWrittenByTheAdminEditorComeBackAsTheTypedCharacters() {
        String saved = "운영 시간은 9시\\~10시, my\\_file\\_name\nA&amp;B &lt;안내&gt;\n\\- 목록이 아닌 줄";

        assertThat(reader.read(saved, Map.of()))
                .containsExactly(new Paragraph(List.of(plain("운영 시간은 9시~10시, my_file_name\nA&B <안내>\n- 목록이 아닌 줄"))));
    }

    private static NoticeSpan plain(String text) {
        return new NoticeSpan(text, false, null);
    }

    private static ItemList.Item item(String text) {
        return new ItemList.Item(List.of(plain(text)));
    }
}
