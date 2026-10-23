package com.jaeychoi.omnime.infrastructure.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListBlock;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.Parser;

import com.jaeychoi.omnime.domain.notice.NoticeBlock;
import com.jaeychoi.omnime.domain.notice.NoticeBodyReader;
import com.jaeychoi.omnime.domain.notice.NoticeImageSize;
import com.jaeychoi.omnime.domain.notice.NoticeSpan;

/**
 * 공지 본문을 덩어리로 나눈다.
 *
 * <p><b>한 줄 바꾸면 그대로 한 줄이다.</b> CommonMark는 문단 안의 한 줄 바꿈(soft break)을 띄어쓰기로 읽지만, 지금까지의 공지는
 * 평문이라 줄 바꿈이 곧 줄 바꿈이었다. 그 글들이 붙어 버리지 않게 soft·hard 둘 다 {@code \n}으로 준다.
 *
 * <p>사진은 문단 안에 섞여 있어도 혼자 한 덩어리로 꺼낸다 — 앱이 사진을 글줄 사이에 끼워 그리지 않는다. 목록·소제목 안의 사진은
 * 버린다. 관리자 에디터가 그런 글을 만들지 않는다.
 *
 * <p>관리자 에디터가 만들 수 없는 것(코드·인용·HTML)은 글자 그대로 문단이 된다. 버리면 운영자가 쓴 글이 말없이 사라진다.
 */
final class CommonmarkNoticeBodyReader implements NoticeBodyReader {

    private final Parser parser;

    CommonmarkNoticeBodyReader(Parser parser) {
        this.parser = parser;
    }

    @Override
    public List<NoticeBlock> read(String markdown, Map<String, NoticeImageSize> imageSizes) {
        List<NoticeBlock> blocks = new ArrayList<>();
        Node document = parser.parse(markdown == null ? "" : markdown);
        for (Node node = document.getFirstChild(); node != null; node = node.getNext()) {
            readBlock(node, imageSizes, blocks);
        }
        return blocks;
    }

    private static void readBlock(Node node, Map<String, NoticeImageSize> imageSizes, List<NoticeBlock> blocks) {
        switch (node) {
            case Heading heading -> {
                // 관리자 에디터는 ##(큰 소제목)와 ###(작은 소제목)만 만든다. #는 큰 쪽, ####부터는 작은 쪽으로 맞춘다.
                List<NoticeSpan> spans = spansOf(heading);
                if (!spans.isEmpty()) {
                    blocks.add(new NoticeBlock.Heading(heading.getLevel() <= 2 ? 1 : 2, spans));
                }
            }
            case Paragraph paragraph -> readParagraph(paragraph, imageSizes, blocks);
            case BulletList list -> blocks.add(new NoticeBlock.ItemList(false, 1, itemsOf(list)));
            case OrderedList list -> {
                Integer start = list.getMarkerStartNumber();
                blocks.add(new NoticeBlock.ItemList(true, start == null ? 1 : start, itemsOf(list)));
            }
            case ThematicBreak ignored -> blocks.add(new NoticeBlock.Divider());
            case BlockQuote quote -> {
                for (Node child = quote.getFirstChild(); child != null; child = child.getNext()) {
                    readBlock(child, imageSizes, blocks);
                }
            }
            case FencedCodeBlock code -> addLiteral(code.getLiteral(), blocks);
            case IndentedCodeBlock code -> addLiteral(code.getLiteral(), blocks);
            case HtmlBlock html -> addLiteral(html.getLiteral(), blocks);
            default -> {}
        }
    }

    private static void readParagraph(
            Paragraph paragraph, Map<String, NoticeImageSize> imageSizes, List<NoticeBlock> blocks) {
        Spans spans = new Spans();
        for (Node node = paragraph.getFirstChild(); node != null; node = node.getNext()) {
            if (node instanceof Image image) {
                spans.flushInto(blocks);
                NoticeImageSize size = imageSizes.get(image.getDestination());
                if (size != null) {
                    blocks.add(
                            new NoticeBlock.Image(image.getDestination(), size.width(), size.height(), altOf(image)));
                }
                continue;
            }
            readInline(node, false, null, spans);
        }
        spans.flushInto(blocks);
    }

    private static List<NoticeBlock.ItemList.Item> itemsOf(ListBlock list) {
        List<NoticeBlock.ItemList.Item> items = new ArrayList<>();
        for (Node node = list.getFirstChild(); node != null; node = node.getNext()) {
            if (node instanceof ListItem item) {
                Spans spans = new Spans();
                readItem(item, spans);
                items.add(new NoticeBlock.ItemList.Item(spans.finish()));
            }
        }
        return items;
    }

    /** 항목 안의 문단·겹친 목록을 줄 바꿈으로 이어 한 덩어리로 편다. */
    private static void readItem(Node container, Spans spans) {
        for (Node child = container.getFirstChild(); child != null; child = child.getNext()) {
            if (child != container.getFirstChild()) {
                spans.add("\n", false, null);
            }
            switch (child) {
                case Paragraph paragraph -> readInlines(paragraph, false, null, spans);
                case Heading heading -> readInlines(heading, false, null, spans);
                case ListBlock nested -> {
                    for (Node item = nested.getFirstChild(); item != null; item = item.getNext()) {
                        if (item != nested.getFirstChild()) {
                            spans.add("\n", false, null);
                        }
                        readItem(item, spans);
                    }
                }
                case FencedCodeBlock code -> spans.add(code.getLiteral(), false, null);
                case IndentedCodeBlock code -> spans.add(code.getLiteral(), false, null);
                case HtmlBlock html -> spans.add(html.getLiteral(), false, null);
                default -> readItem(child, spans);
            }
        }
    }

    private static List<NoticeSpan> spansOf(Node parent) {
        Spans spans = new Spans();
        readInlines(parent, false, null, spans);
        return spans.finish();
    }

    private static void readInlines(Node parent, boolean bold, String link, Spans spans) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
            readInline(node, bold, link, spans);
        }
    }

    private static void readInline(Node node, boolean bold, String link, Spans spans) {
        switch (node) {
            case Text text -> spans.add(text.getLiteral(), bold, link);
            case Code code -> spans.add(code.getLiteral(), bold, link);
            case SoftLineBreak ignored -> spans.add("\n", bold, link);
            case HardLineBreak ignored -> spans.add("\n", bold, link);
            case HtmlInline html -> spans.add(html.getLiteral(), bold, link);
            case StrongEmphasis strong -> readInlines(strong, true, link, spans);
            case Emphasis emphasis -> readInlines(emphasis, bold, link, spans);
            case Link anchor -> readInlines(anchor, bold, safeLink(anchor.getDestination()), spans);
                // 소제목·목록 안이나 링크 안의 사진은 그리지 않는다. 설명 글도 남기지 않는다 — 사진 자리에 글자가 생기면 더 어색하다.
            case Image ignored -> {}
            default -> readInlines(node, bold, link, spans);
        }
    }

    /** 누르면 열리는 주소는 웹 주소만. {@code javascript:}나 앱 안 주소를 공지로 열게 두지 않는다. */
    private static String safeLink(String destination) {
        if (destination == null) {
            return null;
        }
        String lower = destination.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://") ? destination : null;
    }

    private static String altOf(Image image) {
        StringBuilder alt = new StringBuilder();
        collectText(image, alt);
        String trimmed = alt.toString().strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void collectText(Node parent, StringBuilder into) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNext()) {
            switch (node) {
                case Text text -> into.append(text.getLiteral());
                case Code code -> into.append(code.getLiteral());
                case SoftLineBreak ignored -> into.append(' ');
                case HardLineBreak ignored -> into.append(' ');
                default -> collectText(node, into);
            }
        }
    }

    private static void addLiteral(String literal, List<NoticeBlock> blocks) {
        Spans spans = new Spans();
        spans.add(literal, false, null);
        spans.flushInto(blocks);
    }

    /** 굵기와 링크가 같은 이웃 글자를 한 토막으로 묶는다. 앞뒤의 빈 줄은 덜어 낸다. */
    private static final class Spans {

        private final List<NoticeSpan> spans = new ArrayList<>();

        void add(String text, boolean bold, String link) {
            if (text == null || text.isEmpty()) {
                return;
            }
            if (!spans.isEmpty()) {
                NoticeSpan last = spans.getLast();
                if (last.bold() == bold && java.util.Objects.equals(last.link(), link)) {
                    spans.set(spans.size() - 1, new NoticeSpan(last.text() + text, bold, link));
                    return;
                }
            }
            spans.add(new NoticeSpan(text, bold, link));
        }

        /** 모은 것이 글자로 비어 있지 않으면 문단 하나로 내보내고 비운다. */
        void flushInto(List<NoticeBlock> blocks) {
            List<NoticeSpan> finished = finish();
            if (!finished.isEmpty()) {
                blocks.add(new NoticeBlock.Paragraph(finished));
            }
        }

        List<NoticeSpan> finish() {
            List<NoticeSpan> result = new ArrayList<>(spans);
            spans.clear();
            trimEdge(result, true);
            trimEdge(result, false);
            return result;
        }

        private static void trimEdge(List<NoticeSpan> spans, boolean leading) {
            while (!spans.isEmpty()) {
                int index = leading ? 0 : spans.size() - 1;
                NoticeSpan edge = spans.get(index);
                String text = leading ? edge.text().stripLeading() : edge.text().stripTrailing();
                if (!text.isEmpty()) {
                    spans.set(index, new NoticeSpan(text, edge.bold(), edge.link()));
                    return;
                }
                spans.remove(index);
            }
        }
    }
}
