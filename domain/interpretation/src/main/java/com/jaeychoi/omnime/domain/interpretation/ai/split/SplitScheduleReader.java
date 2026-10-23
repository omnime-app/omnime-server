package com.jaeychoi.omnime.domain.interpretation.ai.split;

import java.net.URI;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader.Message;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReader.MessageKind;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;

/**
 * 가르기 → 할 일별 지시문으로 나눠 읽는다. 말을 할 일별 조각으로 자르고(가르기), 조각마다 추가 또는 변경·삭제 지시문을
 * 부른 뒤, 답을 <b>지금 해석 지시문의 답과 같은 모양</b>({@code {"events":[...]}})으로 옮긴다. 그래서 뒤쪽의 대상 찾기·제안
 * 만들기·자동 반영은 그대로다.
 *
 * <p><b>보기(달력에 물은 말)는 찾기 조건만 받아 온다.</b> 보기 지시문의 답을 {@code view}로 그대로 싣고, 일정은 해석 서비스가 찾는다.
 * 보기 조각은 한 입력에 <b>하나만</b> 읽는다 — 답 하나에 조건 하나이고, 가르기가 여럿을 내면 앞의 것이다. 메신저에서 저절로 읽은
 * 말의 보기는 부르지 않는다 — 단톡방의 "내일 뭐해?"는 남에게 물은 말이지 내 달력을 봐 달라는 부탁이 아니다.
 *
 * <p><b>대화의 앞 턴(EARLIER)</b>은 가르기와 변경 지시문에만 싣는다 — REFERENCE와 INPUT 사이다. 번호로 가리킨 대상
 * ({@code target.ref})은 답의 한 건에 {@code ref}로 옮기고, 번호를 무엇으로 풀지는 해석 서비스가 모델이 본 번호 표로 정한다.
 * 가르기가 댄 번호({@code refs})는 변경 지시문의 INPUT 끝에 {@code (points at [1])}로 알려 줄 뿐이고 정하는 것은 변경 지시문이다
 * (2026-09-28 시험과 같은 모양). 추가·보기 지시문은 앞 턴을 보지 않는다.
 *
 * <p><b>메신저 방 묶음</b>(말에 가명이 붙어 있으면)은 가르기에 단톡 규칙을 덧붙이고, INPUT 줄마다 말한 사람과 올라온 시각을
 * 적는다({@code m1 A 09:10 "…"}). 묶음 앞의 말은 가르기에 PREVIOUS로 싣는다 — 문맥일 뿐 조각이 되지 않는다. 추가·변경에는 조각
 * 글과 함께 그 조각이 쓴 방 글과 앞의 말을 THREAD로 보인다 — 가르기가 조각 글을 줄여 날짜·이름을 잃어도 거기서 채운다.
 *
 * <p>번호({@code target.ref})는 <b>앞 턴을 보여 줬을 때만</b> 믿는다 — 앞 턴 없이 댄 번호는 모델이 지어낸 것이다. 방 묶음에서
 * 이름도 때도 없이 가리킨 변경은 버린다 — 남의 대화에서 나온 "4시로 미뤄졌어요"로 내 최근 일정을 옮기지 않는다.
 *
 * <p>이름도 때도 번호도 없이 가리킨 말("그거")은 "최근 일정"({@code recent})으로 옮긴다. 여정은 여정 그대로 두고, 코스는
 * {@code schedule.courseStops}로 옮긴다 — 상한({@code interpretation.max-course-stops})을 넘으면 앞의 것만 남기고
 * {@code courseTruncated}를 세운다.
 *
 * <p>글 없이 사진만 온 요청은 가르기를 건너뛰고 곧바로 추가로 간다 — 사진을 두 번 보내지 않으려고.
 *
 * <p><b>조각이 여럿이면 할 일별 지시문을 함께(동시에) 부른다.</b> 조각끼리는 서로의 답을 보지 않으므로 차례로 부를 까닭이 없고,
 * 기다림은 가르기 + 가장 느린 조각 하나가 된다(2026-09-28 구조 기획). 누가 사진을 받는지·보기를 부를지는 부르기 전에 조각 차례로
 * 정하고, 답은 <b>조각 차례대로</b> 합친다 — 제안의 차례와 기록에 남는 모델·지시문 판이 차례로 불렀을 때와 같다. 한 조각이라도
 * 실패하면 요청이 실패한다(차례로 부를 때와 같다). 조각이 하나면 스레드를 띄우지 않는다.
 */
public class SplitScheduleReader implements ScheduleReader {

    /** 설정을 따로 주지 않은 자리(시험)의 코스 상한. 운영 값은 {@code interpretation.max-course-stops}다. */
    static final int DEFAULT_MAX_COURSE_STOPS = 30;

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final DateTimeFormatter SPOKEN_AT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter REFERENCE_INSTANT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mmXXX EEE", Locale.ENGLISH);
    private static final int ROUTER_MAX_PIECES = 3;
    /** 변경 지시문이 여정의 코스를 고칠 때 쓰는 조치 이름. */
    private static final String COURSE = "COURSE";

    private final AiGateway aiGateway;
    /** 한 입력에서 찾는 일정 수. 조각 수와 할 일별 답의 수가 모두 이것을 넘지 않는다. */
    private final int maxEvents;
    /** 새 일정에 모델이 적을 하위 작업 수의 상한. */
    private final int maxSteps;
    /** 모델이 채우는 메모 글자 수의 상한. */
    private final int maxDescription;
    /** 새 여정 하나에 담는 코스 수의 상한. 넘친 곳은 버리고 {@code courseTruncated}로 알린다. */
    private final int maxCourseStops;
    /** 지금 켜진 지시문 판. */
    private final PromptSource prompts;
    /** AI 가르기 앞의 길 고르기(보기 고르기 모델). 없으면 언제나 AI가 가른다. */
    private final ChooseRoute chooseRoute;

    public SplitScheduleReader(
            AiGateway aiGateway,
            int maxEvents,
            int maxSteps,
            int maxDescription,
            int maxCourseStops,
            PromptSource prompts,
            ChooseRoute chooseRoute) {
        this.aiGateway = aiGateway;
        this.maxEvents = maxEvents;
        this.maxSteps = maxSteps;
        this.maxDescription = maxDescription;
        this.maxCourseStops = maxCourseStops;
        this.prompts = prompts;
        this.chooseRoute = chooseRoute;
    }

    /** 실린 지시문 그대로 — DB를 모르는 자리(시험). */
    public SplitScheduleReader(
            AiGateway aiGateway, int maxEvents, int maxSteps, int maxDescription, int maxCourseStops) {
        this(aiGateway, maxEvents, maxSteps, maxDescription, maxCourseStops, PromptSource.bundled(), null);
    }

    public SplitScheduleReader(AiGateway aiGateway, int maxEvents, int maxSteps, int maxDescription) {
        this(aiGateway, maxEvents, maxSteps, maxDescription, DEFAULT_MAX_COURSE_STOPS);
    }

    @Override
    public Reading read(Input input) {
        Calls calls = new Calls(input, prompts.current());
        Said said = Said.of(input);
        List<Piece> pieces = pointingAtPicked(
                said.hasWords()
                        ? route(calls, said, input.imageUrls().size())
                        : List.of(Piece.photosOnly(said.photoLine())),
                input.picked());

        List<Callable<PieceAnswer>> asks = new ArrayList<>();
        boolean photosSent = input.imageUrls().isEmpty();
        boolean viewAsked = false;
        for (Piece piece : pieces.stream().limit(ROUTER_MAX_PIECES).toList()) {
            switch (piece.job()) {
                case "CREATE" -> {
                    List<URI> photos = photosSent ? List.of() : input.imageUrls();
                    photosSent = true;
                    asks.add(() -> create(calls.forPiece(), said, piece, photos));
                }
                case "MODIFY" -> asks.add(() -> modify(calls.forPiece(), said, piece));
                case "VIEW" -> {
                    // 답 하나에 조건 하나다. 뒤의 보기 조각은 부르지 않는다 — 부르면 돈만 들고 답에 남지 않는다.
                    if (!viewAsked && !input.automatic()) {
                        viewAsked = true;
                        asks.add(() -> view(calls.forPiece(), said, piece));
                    }
                }
                default -> {
                    // 알 수 없는 조각.
                }
            }
        }
        // 가르기가 추가 조각을 내지 않았어도 사진은 읽는다. 사진은 대개 새 일정이다. 사진은 보낸 글과 함께 온 것이라 그 줄로 읽는다.
        if (!photosSent) {
            Line photoLine = said.photoLine();
            Piece photos = new Piece("CREATE", photoLine.message().text(), List.of(photoLine.id()), List.of());
            asks.add(() -> create(calls.forPiece(), said, photos, input.imageUrls()));
        }

        ArrayNode events = NODES.arrayNode();
        JsonNode view = null;
        boolean truncated = false;
        for (PieceAnswer answer : together(asks)) {
            answer.events().forEach(events::add);
            truncated |= answer.truncated();
            view = view == null ? answer.view() : view;
            calls.absorb(answer.calls());
        }
        ObjectNode root = NODES.objectNode();
        root.set("events", events);
        root.put("truncated", truncated || events.size() > maxEvents);
        if (view != null) {
            root.set("view", view);
        }
        return new Reading(root.toString(), calls.models(), calls.versions());
    }

    /**
     * 가르기. 조각마다 할 일(보기·추가·변경), 사용자 말 그대로의 글, 그 글이 온 말. 가르기는 말 전부를 본다 — REFERENCE와
     * INPUT에 말마다 한 줄씩이다.
     */
    private List<Piece> route(Calls calls, Said said, int photoCount) {
        boolean room = said.inRoom();
        Optional<List<Piece>> decided = decidedRoute(calls, said, room);
        if (decided.isPresent()) {
            return decided.get();
        }
        String input = reference(said.lines()) + calls.earlier() + previous(calls.previous()) + "INPUT\n"
                + said.inputLines(photoCount);
        JsonNode answer = calls.ask(
                AiTask.ROUTE,
                room
                        ? SplitPrompts.roomRouter(calls.prompts, calls.hint())
                        : SplitPrompts.router(calls.prompts, calls.hint()),
                input,
                List.of(),
                calls.prompts.version("router"));
        if (room) {
            calls.also(calls.prompts.version("room-router"));
        }
        List<Piece> pieces = new ArrayList<>();
        for (JsonNode piece : answer.path("pieces")) {
            List<String> messages = new ArrayList<>();
            piece.path("messages").forEach(id -> messages.add(id.asText("")));
            List<Integer> refs = new ArrayList<>();
            piece.path("refs").forEach(ref -> {
                if (ref.canConvertToInt()) {
                    refs.add(ref.asInt());
                }
            });
            pieces.add(new Piece(
                    piece.path("job").asText(""),
                    piece.path("text").asText(said.allWords()),
                    said.known(messages),
                    List.copyOf(refs)));
        }
        return pieces;
    }

    /**
     * {@code #}으로 고른 일정이 있으면 변경 조각은 <b>고른 것 전부</b>를 가리킨다. 가르기(모델·보기 고르기 모델)는 번호를 하나만 대거나
     * 대지 않을 수 있다 — "#치과 #팀 회의 날짜 바꿔 줘"는 둘 다다. 사용자가 이미 정한 대상을 모델의 짐작으로 줄이지 않는다.
     */
    private static List<Piece> pointingAtPicked(List<Piece> pieces, List<Integer> picked) {
        if (picked.isEmpty()) {
            return pieces;
        }
        return pieces.stream()
                .map(piece -> "MODIFY".equals(piece.job())
                        ? new Piece(piece.job(), piece.text(), piece.messages(), picked, piece.kind(), piece.repeats())
                        : piece)
                .toList();
    }

    /**
     * 보기 고르기 모델이 고른 길. 고르지 못했으면 비어 있다 — AI가 가른다. 다시 보내며 덧붙인 말(HINT)이 있으면 묻지 않는다: 사용자가 지난 읽기를
     * 고쳐 달라는 것이라 가르기부터 AI가 다시 본다.
     */
    private Optional<List<Piece>> decidedRoute(Calls calls, Said said, boolean room) {
        if (chooseRoute == null || (calls.hint() != null && !calls.hint().isBlank())) {
            return Optional.empty();
        }
        AiCaller caller = new AiCaller(calls.input.userId(), "", calls.input.automatic());
        if (room) {
            if (chooseRoute.roomIsSmallTalk(calls.prompts, said.inputLines(0), caller)) {
                calls.also(calls.prompts.version("route-relevant"));
                return Optional.of(List.of());
            }
            return Optional.empty();
        }
        Optional<ChooseRoute.Decided> decided =
                chooseRoute.decide(calls.prompts, said.allWords(), calls.earlier(), caller);
        if (decided.isEmpty()) {
            return Optional.empty();
        }
        calls.decided(decided.get().model(), decided.get().versions());
        if (ChooseRoute.NONE.equals(decided.get().job())) {
            return Optional.of(List.of());
        }
        List<String> all = said.lines().stream()
                .filter(line -> !line.message().text().isBlank())
                .map(Line::id)
                .toList();
        List<Integer> refs =
                decided.get().ref() == null ? List.of() : List.of(decided.get().ref());
        return Optional.of(List.of(new Piece(
                decided.get().job(),
                said.allWords(),
                all,
                refs,
                decided.get().kind(),
                decided.get().repeats())));
    }

    /**
     * 조각들의 지시문을 함께 부르고 답을 <b>조각 차례대로</b> 돌려준다. 하나면 이 스레드에서 부른다. 실패는 앞 조각의 것부터 그대로
     * 던진다 — 차례로 불렀을 때와 같은 예외가 워커의 재시도 판단에 간다.
     */
    private static List<PieceAnswer> together(List<Callable<PieceAnswer>> asks) {
        if (asks.size() <= 1) {
            return asks.stream().map(SplitScheduleReader::call).toList();
        }
        try (ExecutorService pieces = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<PieceAnswer>> running =
                    asks.stream().map(pieces::submit).toList();
            List<PieceAnswer> answers = new ArrayList<>(running.size());
            for (Future<PieceAnswer> answer : running) {
                answers.add(awaited(answer));
            }
            return answers;
        }
    }

    private static PieceAnswer call(Callable<PieceAnswer> ask) {
        try {
            return ask.call();
        } catch (RuntimeException | Error unchanged) {
            throw unchanged;
        } catch (Exception checked) {
            throw new IllegalStateException(checked);
        }
    }

    private static PieceAnswer awaited(Future<PieceAnswer> answer) {
        try {
            return answer.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while reading the pieces", interrupted);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (failed.getCause() instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(failed.getCause());
        }
    }

    /** 조각 하나의 답 — 옮긴 건들, 잘렸는지, 보기 조건, 그 조각이 부른 모델·지시문 판. */
    private record PieceAnswer(List<JsonNode> events, boolean truncated, JsonNode view, Calls calls) {}

    /** 새 일정. 지금 지시문의 CREATE 모양으로 옮긴다. */
    private PieceAnswer create(Calls calls, Said said, Piece piece, List<URI> photos) {
        List<Line> lines = said.linesOf(piece, !photos.isEmpty());
        boolean room = said.inRoom();
        // 모임 조각은 대화에서 고른 모임에만 — 메신저 방 묶음은 모임 연동이라 이 칸이 없다.
        boolean forTeam = calls.input.forTeam() && !room;
        String input = reference(lines)
                + (forTeam && !calls.input.teamMembers().isEmpty() ? teamMembersLine(calls.input.teamMembers()) : "")
                + thread(room, lines, calls.previous()) + "INPUT\n"
                + said.pieceLine(piece, lines, photos.size());
        // 유형을 확신한 조각은 그 유형의 짧은 지시문으로(4단계). 방 묶음 · AI 가르기의 조각 · 사진만은 유형을 몰라 지금 지시문이다.
        boolean byKind = piece.kind() != null && !room;
        String system = byKind
                ? SplitPrompts.createFor(
                        calls.prompts,
                        piece.kind(),
                        piece.repeats(),
                        latest(lines),
                        maxSteps,
                        maxDescription,
                        maxEvents,
                        forTeam,
                        calls.hint())
                : SplitPrompts.create(
                        calls.prompts, latest(lines), maxSteps, maxDescription, maxEvents, room, forTeam, calls.hint());
        String version = byKind
                ? calls.prompts.version(SplitPrompts.createKey(piece.kind()))
                        + (piece.repeats() && SplitPrompts.repeatable(piece.kind())
                                ? "+" + calls.prompts.version("create-repeat")
                                : "")
                : calls.prompts.version("create");
        if (forTeam) {
            version += "+" + calls.prompts.version("create-team");
        }
        JsonNode answer = calls.ask(AiTask.CREATE, system, input, photos, version);
        List<JsonNode> events = new ArrayList<>();
        for (JsonNode item : answer.path("items")) {
            // 유형 전용 지시문의 유형은 이미 정해졌다 — 모델이 적은 값("생일" 등)을 믿지 않는다(시험에서 기념일 넷이 "생일"을 적었다).
            if (byKind && item instanceof ObjectNode written) {
                written.put("kind", piece.kind());
            }
            events.add(createEvent(item, maxCourseStops));
        }
        return new PieceAnswer(events, answer.path("truncated").asBoolean(false), null, calls);
    }

    /**
     * 있는 일정의 변경·취소·하위 작업. 지금 지시문의 모양으로 옮긴다. 앞 턴(EARLIER)을 싣고, 가르기가 번호를 댔으면 INPUT
     * 끝에 알려 준다.
     */
    private PieceAnswer modify(Calls calls, Said said, Piece piece) {
        List<Line> lines = said.linesOf(piece, false);
        boolean room = said.inRoom();
        boolean withEarlier = !calls.earlier().isEmpty();
        String pointsAt = piece.refs().isEmpty() || !withEarlier ? "" : " (points at " + piece.refs() + ")";
        String input = reference(lines) + calls.earlier() + thread(room, lines, calls.previous()) + "INPUT\n"
                + said.pieceLine(piece, lines, 0) + pointsAt;
        boolean picked = !calls.input.picked().isEmpty();
        JsonNode answer = calls.ask(
                AiTask.MODIFY,
                SplitPrompts.modify(calls.prompts, latest(lines), maxEvents, room, picked, calls.hint()),
                input,
                List.of(),
                calls.prompts.version("modify") + (picked ? "+" + calls.prompts.version("modify-picked") : ""));
        List<JsonNode> events = new ArrayList<>();
        for (JsonNode change : answer.path("changes")) {
            changeEvent(change, withEarlier, room).ifPresent(events::add);
        }
        return new PieceAnswer(events, answer.path("truncated").asBoolean(false), null, calls);
    }

    /**
     * 방 묶음 조각의 THREAD — 앞의 말(번호 없이)과 그 조각이 쓴 방 글(번호와 함께). 방 묶음이 아니면 빈 글이다.
     */
    private static String thread(boolean room, List<Line> lines, List<Message> before) {
        if (!room) {
            return "";
        }
        StringBuilder thread = new StringBuilder("THREAD\n");
        for (Message message : before) {
            thread.append(spoken(message)).append(quoted(message.text())).append('\n');
        }
        for (Line line : lines) {
            thread.append(line.id())
                    .append(' ')
                    .append(spoken(line.message()))
                    .append(quoted(line.message().text()))
                    .append('\n');
        }
        return thread.toString();
    }

    /**
     * 달력에 물은 말 → 찾기 조건. 변경 지시문과 같은 모양(그 조각이 쓴 말의 REFERENCE와 INPUT 한 줄)으로 보낸다. 답이 객체가
     * 아니면 조건 없는 보기(오늘 하루)로 읽는다 — 물은 것은 분명하니 버리지 않는다.
     */
    private PieceAnswer view(Calls calls, Said said, Piece piece) {
        List<Line> lines = said.linesOf(piece, false);
        String input = reference(lines) + "INPUT\n" + said.pieceLine(piece, lines, 0);
        JsonNode answer = calls.ask(
                AiTask.VIEW,
                SplitPrompts.view(calls.prompts, latest(lines), calls.hint()),
                input,
                List.of(),
                calls.prompts.version("view"));
        return new PieceAnswer(List.of(), false, answer.isObject() ? answer : NODES.objectNode(), calls);
    }

    /**
     * 방 묶음 앞의 말 블록({@code PREVIOUS} 아래 {@code A 09:05 "…"} — INPUT 줄과 같은 모양). 문맥이라 번호가 없다 — 번호가 없으니 조각의 {@code messages}에
     * 댈 수도 없다. 없으면 빈 글이다.
     */
    private static String previous(List<Message> before) {
        if (before.isEmpty()) {
            return "";
        }
        StringBuilder block = new StringBuilder("PREVIOUS\n");
        for (Message message : before) {
            block.append(spoken(message)).append(quoted(message.text())).append('\n');
        }
        return block.toString();
    }

    /** 방 글 앞에 붙는 말한 사람과 올라온 시각({@code A 09:10 }). 사용자가 보낸 말이면 빈 글이다. */
    private static String spoken(Message message) {
        if (message.speaker() == null) {
            return "";
        }
        return message.speaker() + ' ' + SPOKEN_AT.format(message.saidAt()) + ' ';
    }

    /** 지시문 예시의 날짜를 뽑는 기준 — 그 조각이 쓴 말 중 가장 늦은 것. */
    private static ZonedDateTime latest(List<Line> lines) {
        return lines.stream()
                .map(line -> line.message().saidAt())
                .max(ZonedDateTime::compareTo)
                .orElseThrow();
    }

    /**
     * 추가 지시문의 한 줄 → 지금 지시문의 CREATE 한 건.
     *
     * <ul>
     *   <li>할 일의 마감({@code dueAt})은 지금처럼 시작 칸에 둔다. 23:59나 0시면 날짜만 준 것이라 종일로.
     *   <li>할 일이 여는 날({@code startAt})도 말했고 그날이 마감 날보다 앞이면 <b>시작 날 ~ 마감 날의 종일 기간</b>이다 — 끝이
     *       마감이다. 하루 종일은 일정 하나에 하나뿐이라 마감 시각은 메모 끝에 "17:00 마감"으로 남긴다(2026-10-02 결정).
     *   <li>시작 연도({@code sinceYear})는 {@code anniversarySinceYear}로.
     *   <li>여정은 종일로 두고 코스({@code stops})를 {@code courseStops}로 옮긴다 — {@code day}·{@code at}·{@code title}·
     *       {@code place}가 {@code day}·{@code time}·{@code title}·{@code location}이 된다. 이름이 없으면 장소를 이름으로 쓰고, 둘 다
     *       없는 줄은 버린다. {@code maxCourseStops}를 넘으면 앞의 것만 남기고 {@code courseTruncated}를 세운다. 여정이 아닌 건의
     *       코스는 옮기지 않는다.
     * </ul>
     */
    static ObjectNode createEvent(JsonNode item, int maxCourseStops) {
        ObjectNode schedule = NODES.objectNode();
        for (String field : List.of(
                "title",
                "startAt",
                "endAt",
                "allDay",
                "location",
                "description",
                "recurrence",
                "recurrenceWeekdays",
                "recurrenceEndAt",
                "steps")) {
            if (item.hasNonNull(field)) {
                schedule.set(field, item.get(field));
            }
        }
        String kind = item.path("kind").asText("PLAIN");
        // 모임 조각의 답 — 함께할 멤버·신청·참여자 편집. 모임을 고르지 않았으면 오지 않는다.
        if (item.path("team").isObject()) {
            schedule.set("team", item.get("team"));
        }
        if (item.hasNonNull("sinceYear")) {
            schedule.set("anniversarySinceYear", item.get("sinceYear"));
        }
        if ("TODO".equals(kind) && item.hasNonNull("dueAt")) {
            if (!todoPeriod(item.path("startAt").asText(null), item.get("dueAt").asText(), schedule)) {
                dueAtToStart(item.get("dueAt").asText(), schedule);
            }
        }
        if ("ITINERARY".equals(kind)) {
            schedule.put("allDay", true);
            courseStops(item.path("stops"), maxCourseStops, schedule);
        }
        schedule.put("kind", kind);
        ObjectNode event = NODES.objectNode();
        event.put("action", "CREATE");
        event.set("confidence", item.path("confidence").isNumber() ? item.get("confidence") : NODES.numberNode(0.8));
        event.set("schedule", schedule);
        return event;
    }

    /** 여는 날이 마감 날보다 앞이면 종일 기간으로 옮기고 참. 아니면(없음·같은 날·뒤·못 읽음) 손대지 않고 거짓. */
    private static boolean todoPeriod(String startAt, String dueAt, ObjectNode schedule) {
        if (startAt == null) {
            return false;
        }
        try {
            LocalDate opens = OffsetDateTime.parse(startAt).toLocalDate();
            OffsetDateTime due = OffsetDateTime.parse(dueAt);
            if (!opens.isBefore(due.toLocalDate())) {
                return false;
            }
            schedule.put(
                    "startAt", opens.atStartOfDay().atOffset(due.getOffset()).toString());
            schedule.put(
                    "endAt",
                    due.toLocalDate()
                            .plusDays(1)
                            .atStartOfDay()
                            .atOffset(due.getOffset())
                            .toString());
            schedule.put("allDay", true);
            LocalTime time = due.toLocalTime().withSecond(0).withNano(0);
            if (!time.equals(LocalTime.of(23, 59)) && !time.equals(LocalTime.MIDNIGHT)) {
                String said = schedule.path("description").asText("");
                String deadline = time + " 마감";
                schedule.put("description", said.isBlank() ? deadline : said + "\n" + deadline);
            }
            return true;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    private static void dueAtToStart(String dueAt, ObjectNode schedule) {
        try {
            OffsetDateTime due = OffsetDateTime.parse(dueAt);
            LocalTime time = due.toLocalTime().withSecond(0).withNano(0);
            if (time.equals(LocalTime.of(23, 59)) || time.equals(LocalTime.MIDNIGHT)) {
                schedule.put(
                        "startAt",
                        due.toLocalDate()
                                .atStartOfDay()
                                .atOffset(due.getOffset())
                                .toString());
                schedule.put("allDay", true);
            } else {
                schedule.put("startAt", dueAt);
            }
        } catch (RuntimeException unreadable) {
            // 읽지 못하는 마감은 버린다. 시작이 없으면 뒤에서 제안이 되지 않는다 — 지금 지시문과 같다.
        }
    }

    private static void courseStops(JsonNode stops, int maxCourseStops, ObjectNode schedule) {
        ArrayNode kept = NODES.arrayNode();
        boolean truncated = false;
        for (JsonNode stop : stops) {
            if (!stop.isObject()) {
                continue;
            }
            String title = textOf(stop, "title");
            String place = textOf(stop, "place");
            if (title == null && place == null) {
                continue;
            }
            if (kept.size() >= maxCourseStops) {
                truncated = true;
                break;
            }
            ObjectNode line = kept.addObject();
            putIfPresent(line, "day", textOf(stop, "day"));
            putIfPresent(line, "time", textOf(stop, "at"));
            line.put("title", title != null ? title : place);
            putIfPresent(line, "location", place);
        }
        if (!kept.isEmpty()) {
            schedule.set("courseStops", kept);
        }
        if (truncated) {
            schedule.put("courseTruncated", true);
        }
    }

    private static String textOf(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText().strip() : null;
    }

    private static void putIfPresent(ObjectNode node, String field, String value) {
        if (value != null) {
            node.put(field, value);
        }
    }

    /**
     * 변경·삭제 지시문의 한 줄 → 지금 지시문의 UPDATE·CANCEL·STEPS·COURSE 한 건. {@code target}은 {@code reference}로,
     * {@code set}은 {@code changes}로, {@code steps}는 {@code stepChanges}로, {@code course}는 {@code courseChanges}로.
     *
     * <p><b>앞 턴의 번호({@code target.ref})는 한 건의 {@code ref}로 옮긴다</b> — 무엇을 가리키는지는 해석 서비스가 모델이 본 번호
     * 표로 푼다. 번호와 함께 온 이름·때는 {@code reference}에 그대로 남아, 번호를 풀지 못했을 때 그것으로 찾는다. 번호도 이름도 때도
     * 없이 가리킨 대상("그거")만 최근 일정({@code recent})으로 옮긴다 — 방 묶음에서는 그런 변경을 버린다(빈 값).
     *
     * @param withEarlier 앞 턴을 보여 줬는지. 아니면 번호는 모델이 지어낸 것이라 버린다
     * @param room 방 묶음인지
     */
    private static Optional<ObjectNode> changeEvent(JsonNode change, boolean withEarlier, boolean room) {
        ObjectNode reference = NODES.objectNode();
        JsonNode target = change.path("target");
        for (String field : List.of("scope", "query", "from", "to", "location", "allDay", "occurrenceScope")) {
            if (target.hasNonNull(field)) {
                reference.set(field, target.get(field));
            }
        }
        // 반복의 "이번만·앞으로"를 target 밖(변경 한 줄 바로 아래)에 적는 모델이 있다(gemini, 2026-10-02 실측). 버리면 반복 전체가 바뀐다.
        if (!reference.hasNonNull("occurrenceScope") && change.hasNonNull("occurrenceScope")) {
            reference.set("occurrenceScope", change.get("occurrenceScope"));
        }
        boolean numbered = withEarlier && target.path("ref").canConvertToInt();
        boolean named = reference.hasNonNull("query") || reference.hasNonNull("from");
        boolean course = COURSE.equalsIgnoreCase(change.path("action").asText(""));
        if (!numbered && !named && room) {
            return Optional.empty();
        }
        // 코스 고치기는 여행 이름 없이 곳만 말해도 된다("초당 순두부 빼줘") — "최근 일정"이 아니라 그 곳을 가진 여정을 서버가
        // 찾는다. 코스의 날은 곳의 날이지 여정을 찾는 기간이 아니라 버린다.
        if (course) {
            reference.remove(List.of("from", "to", "recent"));
        } else if (!numbered && !named) {
            reference.put("recent", true);
            reference.remove(List.of("query", "from", "to"));
        }
        if (!reference.hasNonNull("scope")) {
            reference.put("scope", "ONE");
        }
        ObjectNode event = NODES.objectNode();
        String action = change.path("action").asText("UPDATE");
        // 하위 작업만 바꾸면서 UPDATE라고 적는 모델이 있다(gemini, 2026-10-02 실측). 바꿀 칸이 없으면 하위 작업 변경이다.
        if ("UPDATE".equals(action)
                && change.path("set").isEmpty()
                && change.path("steps").isObject()) {
            action = "STEPS";
        }
        event.put("action", action);
        if (numbered) {
            event.put("ref", target.path("ref").asInt());
        }
        event.set(
                "confidence", change.path("confidence").isNumber() ? change.get("confidence") : NODES.numberNode(0.8));
        event.set("reference", reference);
        if (change.path("set").isObject()) {
            event.set("changes", change.get("set"));
        }
        if (change.path("steps").isObject()) {
            event.set("stepChanges", change.get("steps"));
        }
        if (course && change.path("course").isObject()) {
            event.set("courseChanges", courseChanges(change.get("course")));
        }
        return Optional.of(event);
    }

    /**
     * 변경 지시문의 {@code course} → 지금 모양의 {@code courseChanges}. 곳마다 {@code at}·{@code place}를 {@code time}·
     * {@code location}으로 옮기고(새 여정의 코스와 같은 이름), 모르는 칸은 버린다 — 모델이 덧붙인 칸 하나로 해석 전체가 죽지 않게.
     */
    static ObjectNode courseChanges(JsonNode course) {
        ObjectNode changes = NODES.objectNode();
        ArrayNode add = changes.putArray("add");
        for (JsonNode stop : course.path("add")) {
            if (stop.isObject()) {
                add.add(courseStop(stop));
            }
        }
        ArrayNode change = changes.putArray("change");
        for (JsonNode item : course.path("change")) {
            if (item.path("stop").isObject() && item.path("set").isObject()) {
                ObjectNode line = change.addObject();
                line.set("stop", courseStop(item.get("stop")));
                line.set("set", courseStop(item.get("set")));
            }
        }
        ArrayNode remove = changes.putArray("remove");
        for (JsonNode stop : course.path("remove")) {
            if (stop.isObject()) {
                remove.add(courseStop(stop));
            } else if (stop.isTextual()) {
                // 이름만 적은 빼기("remove":["경포대"])도 읽는다.
                remove.addObject().put("title", stop.asText());
            }
        }
        return changes;
    }

    /**
     * 곳 하나. 날이 수(또는 수만 적은 글)면 여정의 몇째 날({@code tripDay})이다 — "둘째 날"은 있는 여정의 기간을 아는 서버가 푼다.
     */
    private static ObjectNode courseStop(JsonNode stop) {
        ObjectNode line = NODES.objectNode();
        JsonNode day = stop.path("day");
        if (day.canConvertToInt() && day.isIntegralNumber()) {
            line.put("tripDay", day.asInt());
        } else if (day.isTextual() && day.asText().strip().matches("\\d{1,2}")) {
            line.put("tripDay", Integer.parseInt(day.asText().strip()));
        } else {
            putIfPresent(line, "day", textOf(stop, "day"));
        }
        putIfPresent(line, "time", textOf(stop, "at"));
        putIfPresent(line, "title", textOf(stop, "title"));
        putIfPresent(line, "location", textOf(stop, "place"));
        return line;
    }

    /**
     * 기준 시각과 날짜 표. 지금 지시문이 확인한 방법이다 — 모델은 날짜 계산을 할 줄 알지만 중간에 버린다. 표를 주면
     * 베껴 쓴다. 지시문은 고정해 두고 바뀌는 값은 모두 여기(사용자 쪽)에 둔다.
     *
     * <p><b>말마다 한 줄이다.</b> 9월 20일에 적은 메모의 "내일"과 오늘 보낸 글의 "내일"은 다른 날이라, 말마다 제 기준 시각과
     * 날짜 표를 준다({@code m1 written …}, {@code m2 sent …}). 시간대는 사람 하나에 하나라 머리에 한 번만 적는다.
     */
    private static String reference(List<Line> lines) {
        StringBuilder reference = new StringBuilder("REFERENCE\nzone=")
                .append(lines.getFirst().message().saidAt().getZone().getId())
                .append('\n');
        for (Line line : lines) {
            reference
                    .append(referenceLine(
                            line.id(), line.message().kind(), line.message().saidAt()))
                    .append('\n');
        }
        return reference.toString();
    }

    /** 고른 모임의 멤버 이름 한 줄(REFERENCE 안, 바뀌는 값 자리). */
    static String teamMembersLine(List<String> members) {
        return "team members: " + String.join(", ", members) + "\n";
    }

    /**
     * 말 한 마디의 기준 시각과 날짜 표 한 줄({@code m1 sent 2026-09-28T10:00+09:00 Mon · today=… next week=…}). 분석
     * 지시문도 같은 줄을 쓴다 — 모델이 두 모양을 따로 배우지 않게.
     */
    static String referenceLine(String id, MessageKind kind, ZonedDateTime at) {
        LocalDate today = at.toLocalDate();
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return id + ' ' + kind.label() + ' ' + REFERENCE_INSTANT.format(at)
                + " · today=" + today
                + " tomorrow=" + today.plusDays(1)
                + " this week=" + monday + ".." + monday.plusDays(6)
                + " next week=" + monday.plusWeeks(1) + ".."
                + monday.plusWeeks(1).plusDays(6);
    }

    private static String quoted(String text) {
        return new TextNode(text).toString();
    }

    private static String photos(int count) {
        return count == 0 ? "" : " (photo " + count + ")";
    }

    /**
     * @param messages 이 조각이 쓴 말의 번호({@code m1}…). 가르기가 말해 주지 않았거나 모르는 번호뿐이면 비어 있고, 그때는 말 전부다
     * @param refs 가르기가 댄 앞 턴의 번호. 변경 지시문에 알려 줄 뿐이다 — 무엇을 가리키는지는 변경 지시문이 정한다
     */
    /**
     * @param kind 길 고르기가 확신한 추가할 것의 유형 — 있으면 유형 전용 추가 지시문으로 간다. AI 가르기가 낸 조각은 비어 있다
     * @param repeats 반복한다고 말했나(유형 전용 지시문에 반복 규칙)
     */
    private record Piece(
            String job, String text, List<String> messages, List<Integer> refs, String kind, boolean repeats) {

        Piece(String job, String text, List<String> messages, List<Integer> refs) {
            this(job, text, messages, refs, null, false);
        }

        static Piece photosOnly(Line photoLine) {
            return new Piece("CREATE", "", List.of(photoLine.id()), List.of());
        }
    }

    /** 번호를 붙인 말 한 마디. 번호는 {@code m1}부터 차례대로다. */
    private record Line(String id, Message message) {}

    /**
     * 한 입력의 말 전부와 그 번호. 메모가 적은 차례로 먼저, 직접 보낸 글이 마지막이다.
     *
     * <p><b>사진은 보낸 글의 것이다.</b> 글 없이 사진만 보냈으면 빈 글의 {@code sent} 줄을 하나 두고 사진을 거기 단다 — 사진에도
     * 기준 시각이 있어야 "이번 주 토요일"이 풀린다.
     */
    private record Said(List<Line> lines, Line photoLine) {

        static Said of(Input input) {
            List<Line> lines = new ArrayList<>();
            for (Message message : input.messages()) {
                lines.add(new Line("m" + (lines.size() + 1), message));
            }
            Line photoLine = lines.stream()
                    .filter(line -> line.message().kind() == MessageKind.SENT)
                    .reduce((first, second) -> second)
                    .orElse(null);
            if (photoLine == null && (!input.imageUrls().isEmpty() || lines.isEmpty())) {
                photoLine = new Line("m" + (lines.size() + 1), Message.sent("", input.now()));
                lines.add(photoLine);
            }
            if (photoLine == null) {
                photoLine = lines.getLast();
            }
            return new Said(List.copyOf(lines), photoLine);
        }

        /** 메신저 방 묶음인지 — 말에 가명이 붙어 있다. */
        boolean inRoom() {
            return lines.stream().anyMatch(line -> line.message().speaker() != null);
        }

        boolean hasWords() {
            return lines.stream().anyMatch(line -> !line.message().text().isBlank());
        }

        String allWords() {
            return lines.stream()
                    .map(line -> line.message().text())
                    .filter(text -> !text.isBlank())
                    .reduce((first, second) -> first + "\n" + second)
                    .orElse("");
        }

        /** 가르기가 댄 번호 중 실제로 있는 것. */
        List<String> known(List<String> ids) {
            return ids.stream()
                    .filter(id -> lines.stream().anyMatch(line -> line.id().equals(id)))
                    .distinct()
                    .toList();
        }

        /** 그 조각이 쓴 말. 번호가 없으면 전부다. 사진을 싣는 조각은 사진이 온 줄도 함께 본다. */
        List<Line> linesOf(Piece piece, boolean withPhotos) {
            if (piece.messages().isEmpty()) {
                return lines;
            }
            return lines.stream()
                    .filter(line -> piece.messages().contains(line.id()) || (withPhotos && line == photoLine))
                    .toList();
        }

        /** 가르기의 INPUT — 말마다 한 줄. 사진은 보낸 글의 줄에 단다. */
        String inputLines(int photoCount) {
            StringBuilder input = new StringBuilder();
            for (Line line : lines) {
                String text = line.message().text();
                String photos = line == photoLine ? photos(photoCount) : "";
                if (text.isBlank() && photos.isEmpty()) {
                    continue;
                }
                if (!input.isEmpty()) {
                    input.append('\n');
                }
                input.append(line.id()).append(' ').append(spoken(line.message()));
                input.append(text.isBlank() ? photos.strip() : quoted(text) + photos);
            }
            return input.toString();
        }

        /**
         * 추가·변경 지시문의 INPUT — 그 조각의 글 한 줄. 번호는 그 조각이 쓴 말이다 — 여러 말을 이은 조각이면
         * {@code m1+m2}처럼 잇는다. 모델은 REFERENCE에서 번호마다 기준 시각을 찾는다.
         */
        String pieceLine(Piece piece, List<Line> used, int photoCount) {
            String ids = used.stream()
                    .filter(line -> !line.message().text().isBlank() || (photoCount > 0 && line == photoLine))
                    .map(Line::id)
                    .reduce((first, second) -> first + "+" + second)
                    .orElse(used.getLast().id());
            String words = piece.text() == null || piece.text().isBlank() ? "" : quoted(piece.text());
            return ids + " " + words + photos(photoCount);
        }
    }

    /** 한 입력을 읽는 동안 부른 것들. 답한 모델과 지시문 판을 모아 기록으로 남긴다. */
    private final class Calls {
        private final Input input;
        /** 이 입력을 읽는 내내 쓰는 지시문 판. 도중에 판이 바뀌어도 글과 기록이 어긋나지 않게 처음에 한 번 묻는다. */
        private final PromptCatalog prompts;

        private final Set<String> models = new LinkedHashSet<>();
        private final Set<String> versions = new LinkedHashSet<>();

        private Calls(Input input, PromptCatalog prompts) {
            this.input = input;
            this.prompts = prompts;
        }

        private String hint() {
            return input.hint();
        }

        /** 앞 턴 블록. 없으면 빈 글이다. */
        private String earlier() {
            return input.earlier();
        }

        /** 방 묶음 앞의 말. 없으면 비어 있다. */
        private List<Message> previous() {
            return input.previous();
        }

        private JsonNode ask(AiTask task, String system, String text, List<URI> photos, String version) {
            AiResponse response = aiGateway.generate(new AiRequest(
                    system, text, photos, new AiCaller(input.userId(), version, input.automatic()), task));
            models.add(response.model());
            versions.add(version);
            try {
                return JSON.readTree(stripCodeFence(response.content()));
            } catch (JsonProcessingException unreadable) {
                throw new IllegalStateException("AI returned an invalid " + task.key() + " response", unreadable);
            }
        }

        /** 이 입력을 읽은 지시문 판에 덧붙은 판(방 묶음의 규칙). */
        private void also(String version) {
            versions.add(version);
        }

        /** 길을 고른 보기 고르기 호출의 모델과 질문 판. */
        private void decided(String model, List<String> versionsAsked) {
            models.add(model);
            versions.addAll(versionsAsked);
        }

        /** 조각 하나를 부를 자리. 조각끼리 함께 돌므로 기록을 따로 모았다가 차례대로 합친다({@link #absorb}). */
        private Calls forPiece() {
            return new Calls(input, prompts);
        }

        private void absorb(Calls piece) {
            models.addAll(piece.models);
            versions.addAll(piece.versions);
        }

        private String models() {
            return String.join(",", models);
        }

        private String versions() {
            return String.join("+", versions);
        }
    }

    private static String stripCodeFence(String value) {
        String trimmed = value.strip();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        return trimmed.replaceFirst("^```(?:json)?", "")
                .replaceFirst("```$", "")
                .strip();
    }
}
