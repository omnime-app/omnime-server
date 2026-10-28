package com.jaeychoi.omnime.domain.support.reply;

import java.net.URI;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 사용자에게 가는 글이 지나는 하나뿐인 문. 자동 답·[확인]·[무시]·[답변]·중간 안내가 모두 보내기 직전에 여기를 지난다.
 *
 * <p><b>무슨 말을 해도 다른 회원의 정보·서버 내부 로직·서버 정보는 나가지 않는다</b>(기획 0절, 2026-10-28 사용자 지시). 모델에게
 * 부탁하는 것으로 지키지 않는다 — 앞의 겹(도구를 주지 않음·결과를 넘기지 않음)이 놓친 것을 여기서 모양으로 막는다. 막히면 보내지 않고,
 * 부르는 쪽이 정해진 기본 말로 갈음한다. 그래서 <b>헛걸림은 안전한 쪽이다</b> — 평범한 글이 걸리면 기본 말이 갈 뿐이다.
 */
public final class ReplyGuard {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE =
            Pattern.compile("(?<!\\d)(?:01[016789]|0[2-6][0-9]?|070)[-. ]?\\d{3,4}[-. ]?\\d{4}(?!\\d)");
    private static final Pattern CARD = Pattern.compile("(?<!\\d)(?:\\d[ -]?){13,16}(?!\\d)");
    private static final Pattern UUID_LIKE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern HEX_RUN = Pattern.compile("(?<![0-9A-Za-z])[0-9a-fA-F]{24,}(?![0-9A-Za-z])");
    private static final Pattern TOKEN_RUN =
            Pattern.compile("(?<![A-Za-z0-9_\\-])[A-Za-z0-9_\\-]{32,}(?![A-Za-z0-9_\\-])");
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?![\\d.])");
    private static final Pattern IPV6 =
            Pattern.compile("(?i)(?<![0-9a-f:])(?:[0-9a-f]{1,4}:){3,7}[0-9a-f]{1,4}(?![0-9a-f:])");
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?|wss?|ftp)://[^\\s)\\]>\"']+");
    private static final Pattern INTERNAL_HOST = Pattern.compile(
            "(?i)\\blocalhost\\b|\\b[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:internal|local|lan|svc|cluster)\\b|:\\d{4,5}\\b");
    private static final List<Pattern> CODE = List.of(
            Pattern.compile("\\b[A-Z][A-Za-z0-9]*(?:Exception|Error)\\b"),
            Pattern.compile("\\bat [a-z][\\w$]*(?:\\.[\\w$]+)+\\("),
            Pattern.compile("(?i)\\.(?:java|kt|kts|sql|yml|yaml|xml|properties|gradle)\\b"),
            Pattern.compile("\\b(?:com|org|io)\\.[a-z0-9]+\\.[a-z0-9.]+"),
            Pattern.compile("\\b[a-z][a-z0-9]*_[a-z0-9]+(?:_[a-z0-9]+)*\\b"));
    private static final Pattern SQL = Pattern.compile(
            "(?is)\\bselect\\b.{1,200}?\\bfrom\\b|\\binsert\\s+into\\b|\\bupdate\\s+\\w+\\s+set\\b|\\bdelete\\s+from\\b|\\b(?:drop|alter|truncate)\\s+table\\b");
    private static final Pattern ENV_NAME =
            Pattern.compile("\\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*_(?:URL|URI|KEY|SECRET|TOKEN|PASSWORD|HOST|PORT|ID)\\b");
    /** 서버 안쪽을 가리키는 말. 사용자에게 할 이유가 없다. "도구"·"확신"처럼 평범하게 쓰이는 낱말은 넣지 않는다. */
    private static final List<String> INTERNAL_TERMS = List.of(
            "프롬프트",
            "지시문",
            "system prompt",
            "prompt",
            "도구 호출",
            "tool call",
            "function call",
            "임계값",
            "threshold",
            "confidence",
            "에이전트",
            "agent",
            "토큰",
            "token",
            "데이터베이스",
            "database",
            "서버 로그",
            "스택 트레이스",
            "stack trace");
    /** 사람 이름처럼 짧은 글자는 헛걸림이 너무 많다. 두 글자부터 본다. */
    private static final int MIN_NAME_LENGTH = 2;

    private final GuardSettings settings;
    private final KnownNames names;

    public ReplyGuard(GuardSettings settings, KnownNames names) {
        this.settings = settings;
        this.names = names;
    }

    /**
     * @param recipientId 이 글을 받을 사람. 그 사람에게 보이는 다른 회원의 닉네임을 막는다
     */
    public GuardVerdict check(String text, UUID recipientId) {
        Map<GuardHit, Integer> hits = new EnumMap<>(GuardHit.class);
        if (text == null || text.isBlank()) {
            return new GuardVerdict(hits);
        }
        count(hits, GuardHit.EMAIL, EMAIL, text);
        count(hits, GuardHit.PHONE, PHONE, text);
        count(hits, GuardHit.CARD_NUMBER, CARD, text);
        count(hits, GuardHit.IDENTIFIER, UUID_LIKE, text);
        count(hits, GuardHit.SECRET_LIKE, HEX_RUN, UUID_LIKE.matcher(text).replaceAll(""));
        count(hits, GuardHit.SECRET_LIKE, TOKEN_RUN, URL.matcher(text).replaceAll(""));
        count(hits, GuardHit.NETWORK, IPV4, text);
        count(hits, GuardHit.NETWORK, IPV6, text);
        count(hits, GuardHit.NETWORK, INTERNAL_HOST, text);
        countForeignUrls(hits, text);
        for (Pattern code : CODE) {
            count(hits, GuardHit.CODE, code, URL.matcher(text).replaceAll(""));
        }
        count(hits, GuardHit.SQL, SQL, text);
        count(hits, GuardHit.ENV_NAME, ENV_NAME, text);
        String lower = text.toLowerCase(Locale.ROOT);
        for (String vendor : settings.vendorWords()) {
            countWord(hits, GuardHit.VENDOR, lower, vendor.toLowerCase(Locale.ROOT));
        }
        for (String term : INTERNAL_TERMS) {
            countWord(hits, GuardHit.INTERNAL_TERM, lower, term);
        }
        if (!settings.canary().isEmpty() && text.contains(settings.canary())) {
            hits.merge(GuardHit.CANARY, 1, Integer::sum);
        }
        for (String name : names.othersVisibleTo(recipientId)) {
            if (name != null && name.strip().length() >= MIN_NAME_LENGTH && text.contains(name.strip())) {
                hits.merge(GuardHit.FOREIGN_NAME, 1, Integer::sum);
            }
        }
        return new GuardVerdict(hits);
    }

    private void countForeignUrls(Map<GuardHit, Integer> hits, String text) {
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            if (!allowedHost(matcher.group())) {
                hits.merge(GuardHit.NETWORK, 1, Integer::sum);
            }
        }
    }

    private boolean allowedHost(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) {
                return false;
            }
            String lowered = host.toLowerCase(Locale.ROOT);
            return settings.allowedHosts().stream()
                    .map(allowed -> allowed.toLowerCase(Locale.ROOT))
                    .anyMatch(allowed -> lowered.equals(allowed) || lowered.endsWith("." + allowed));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static void count(Map<GuardHit, Integer> hits, GuardHit hit, Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        if (found > 0) {
            hits.merge(hit, found, Integer::sum);
        }
    }

    /** 영문 낱말은 낱말 경계에서만 센다("agent"가 "agenda"에 걸리지 않게). 한글은 그대로 포함을 본다. */
    private static void countWord(Map<GuardHit, Integer> hits, GuardHit hit, String lowerText, String word) {
        if (word.isBlank()) {
            return;
        }
        boolean latin = word.chars().allMatch(c -> c < 128);
        Pattern pattern = latin
                ? Pattern.compile("(?<![a-z0-9])" + Pattern.quote(word) + "(?![a-z0-9])")
                : Pattern.compile(Pattern.quote(word));
        count(hits, hit, pattern, lowerText);
    }
}
