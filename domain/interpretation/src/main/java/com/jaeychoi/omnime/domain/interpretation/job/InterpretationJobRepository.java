package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;

/** 해석 잡의 진실. Redis가 통째로 사라져도 여기 남은 {@code status}만으로 전부 복구된다. */
public interface InterpretationJobRepository {

    InterpretationJob save(InterpretationJob job);

    /**
     * 이미 같은 방 글이나 같은 방 묶음으로 만들어진 잡이 있으면 아무것도 하지 않고 빈 값을 돌려준다. 판정은 애플리케이션 검사가
     * 아니라 유니크 인덱스 둘이 한다 — 받아 둔 메시지 하나는 말 하나에만({@code interpretation_job_messages.source_message_id}),
     * 묶음 하나는 받는 사람(연동)마다 잡 하나에만({@code (source_bundle_id, source_connection_id)}) 담긴다.
     */
    Optional<InterpretationJob> saveIfAbsent(InterpretationJob job);

    /**
     * 한도가 남아 있을 때만 저장한다. 남지 않았으면 아무것도 쓰지 않고 빈 값을 돌려준다.
     *
     * <p><b>세는 것과 쓰는 것이 한 트랜잭션 안에 있어야 한다.</b> 세고 나서 저장하는 사이가 열려
     * 있으면 초과분이 <b>부르는 쪽의 스레드 수</b>만큼 늘어난다 -- 상한 3에 두 칸을 쓴 사용자가 여덟을
     * 한꺼번에 밀어 넣으면 열 건이 통과했고, 통과한 잡은 전부 모델을 부른다. "대략 그만큼"이라는
     * 느슨함은 넘는 양이 <b>우리가 정하는 값</b>일 때만 성립하는데, 그 창의 크기는 클라이언트가 정했다.
     *
     * <p>{@code limit}과 구간을 인자로 받는 이유는 그것이 사람마다 다르기 때문이다. 구독이 들어오면
     * 구간은 결제일에 걸린다 -- 어댑터가 그 차이를 알 필요는 없다.
     *
     * <p>이 잡이 <b>한도를 깎는 잡</b>이라는 전제가 있다. 연동에서 흘러들어온 것은 여기로 오지 않는다.
     *
     * <p>앱이 붙인 id의 말이 이미 있어 저장에 실패하면 {@link DuplicateInterpretationMessageException}이다 — 잠금 안에서
     * 먼저 보고 오므로({@link #lockQuota}) 정상 경로에서는 일어나지 않는다.
     *
     * <p><b>분석 잡은 같은 잠금 안에서 먼저 하나를 더 본다</b> — 같은 사람이 같은 일정을 이미 분석하고 있으면(대기·실행 중,
     * 이 잡 자신은 빼고) 세기 전에 {@link AnalysisInProgressException}이다. 그래서 두 번 누른 쪽은 한도를 깎지 않는다.
     */
    Optional<InterpretationJob> saveIfWithinQuota(InterpretationJob job, int limit, Instant startsAt, Instant resetsAt);

    /**
     * 이 사람의 한도 잠금을 <b>부르는 쪽 트랜잭션이 끝날 때까지</b> 잡는다. {@link #saveIfWithinQuota}가 거는 것과 같은
     * 잠금이고, 같은 트랜잭션 안에서 다시 잡아도 막히지 않는다.
     *
     * <p>보내기가 메모를 빼기 <b>전에</b> 이것을 먼저 잡는다. 같은 말을 두 번 보낸 둘을 줄 세워 뒤에 온 쪽이 앞의 것을 보게
     * 하고, 잠금 순서(한도 → 메모)를 모든 보내기에서 같게 둔다.
     */
    void lockQuota(UUID userId);

    /**
     * 이 사람의 한도 잠금을 잡은 <b>한 트랜잭션 안에서</b> {@code work}를 한다. 부르는 쪽 트랜잭션이 있으면 그 안에서, 없으면
     * 여기서 연다. 안에서 {@link #saveIfWithinQuota}가 같은 잠금을 다시 잡아도 막히지 않는다.
     *
     * <p>AI 대화의 줄 세우기가 이것을 쓴다. 기다리는 묶음에 말을 붙이는 것과 그 묶음을 올려 보내는 것이 같은 잠금 아래 줄을
     * 서야 <b>이미 올라간 묶음에 말이 붙어 읽히지 않고 사라지는 일</b>이 없다. 워커처럼 트랜잭션 없이 부르는 자리에서도 잠금이
     * 일을 마칠 때까지 이어져야 하므로 {@link #lockQuota}와 따로 둔다 — 그쪽은 부르는 쪽 트랜잭션에 기댄다.
     */
    <T> T withQuotaLock(UUID userId, Supplier<T> work);

    /**
     * 이 사람의 기다리는 묶음({@link InterpretationJobStatus#WAITING}). <b>줄에 선 차례</b>(한도를 깎은 때, 같으면 id)다 — 앞의
     * 것이 먼저 올라가고, 새 말은 맨 뒤의 것에 붙는다. 보통 없거나 하나다.
     */
    List<InterpretationJob> findWaiting(UUID userId);

    /**
     * 이 사람의 대화 요청({@link InterpretationJob#conversational}) 중 대기·실행 중({@code PENDING}·{@code RUNNING})인 것이
     * 있는지. 있으면 새 말은 기다리는 묶음으로 가고, 기다리는 묶음은 올라가지 않는다.
     *
     * <p>어댑터는 이 판정을 SQL로 한다 — 대화 요청을 가르는 조건이 {@link InterpretationJob#conversational}과 같아야 한다.
     */
    boolean hasConversationInFlight(UUID userId);

    /**
     * 기다리는 묶음 하나를 {@code PENDING}으로 올리고 {@code queuedAt}을 적는다. <b>{@code WAITING}일 때만</b> 고치므로 올렸는지를
     * 돌려준다 — 이미 올라갔거나 지워졌으면 {@code false}다.
     */
    boolean promote(UUID id, Instant queuedAt);

    /**
     * 기다리는 묶음이 있는데 <b>앞에서 도는 대화 요청이 없는</b> 사람들. 앞의 요청이 끝난 뒤 올려 보내기 전에 워커가 죽으면 묶음이
     * 영원히 기다린다 — 복구 스윕이 이것으로 되찾는다. 가장 오래 기다린 사람부터다.
     */
    List<UUID> findUserIdsWithIdleWaiting(int limit);

    /**
     * 앱이 붙인 id의 말이 든 요청. id는 사람마다 유일하다 — {@code (user_id, client_message_id)} 유니크 인덱스가 지킨다.
     */
    Optional<InterpretationJob> findByClientMessageId(UUID userId, UUID clientMessageId);

    /**
     * 메신저에서 읽은 글의 잡을 <b>처음 본 것이고 한 달 AI 비용 예산이 남아 있을 때만</b> 저장한다. 처음 본 것인지는
     * {@link #saveIfAbsent}와 같은 두 기준(받아 둔 메시지, 묶음 × 연동)이다. 횟수 한도는
     * 보지 않는다(사용자가 누른 것이 아니다). 세는 것과 쓰는 것은 {@link #saveIfWithinQuota}와 같은 잠금 안에서 한다.
     */
    Optional<InterpretationJob> saveReceivedIfWithinBudget(
            InterpretationJob job, Instant startsAt, Instant resetsAt, AiCostBudget budget);

    /**
     * 이 사용자가 {@code since} 이후 <b>스스로 일으킨</b> 해석 수. 무료 상한을 세는 자리다.
     *
     * <p><b>연동에서 흘러들어온 것은 세지 않는다.</b> 사용자가 누른 것이 아니기 때문이다 — 단톡방에
     * 메시지가 왔다는 이유로 한도가 줄면, 앱을 열지도 않은 사람이 "다 썼다"를 만난다.
     *
     * <p><b>재시도는 센다.</b> 원본이 어디서 왔든 "다시 보내기"는 사용자가 앱을 열어 누른 것이고,
     * 모델을 새로 부른다 — 원본이 이미 한 번 셌다고 해서 두 번째 호출이 공짜가 되지는 않는다.
     *
     * <p><b>상태를 가리지 않는다.</b> 실패한 해석도 모델을 부른 뒤에 실패하므로 비용은 이미 나갔고,
     * 성공한 것만 세면 실패를 반복해 상한을 우회할 수 있다.
     *
     * @param userSubmittedSources {@code InterpretationSource.userSubmittedValues()}
     */
    long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt);

    /**
     * 붙잡아 둔 요청 한 페이지. 새것부터.
     *
     * <p><b>통째로 주지 않는다.</b> 보류는 한도를 넘긴 뒤로 계속 쌓이기만 하고 스스로 줄지 않는다 —
     * 한 달에 수백 건이 될 수 있고, 그것을 한 번에 내려보내면 열리지 않는 화면이 된다.
     *
     * <p>{@code afterId}가 {@code null}이면 첫 페이지다. 커서가 id인 것은 잡 id가 UUIDv7이라 값
     * 자체가 시간순이고 유일하기 때문이다 — 만든 때로 자르면 같은 순간에 들어온 둘이 페이지 경계에서
     * 하나씩 사라지거나 두 번 나온다.
     */
    List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit);

    /**
     * 붙잡아 둔 요청 전체 개수.
     *
     * <p>무한 스크롤은 총 개수를 필요로 하지 않지만 이 화면은 필요하다 — 목록 머리의 "3건"과 아크
     * 위의 배지가 그 숫자이고, <b>지금까지 불러온 만큼</b>을 쓰면 스크롤할 때마다 숫자가 늘어난다.
     */
    long countHeld(UUID userId);

    /**
     * 붙잡아 둔 요청이 하나라도 있는 사용자들.
     *
     * <p>사용자 단위로 접어서 돌려준다 — 알림은 사람에게 한 통이지 붙잡힌 요청마다 한 통이 아니다.
     * 한도가 풀린 사람에게 보관함에 든 수만큼 알림이 울리면 그것은 안내가 아니라 소음이다.
     *
     * <p>{@code limit}으로 끊는 이유는 이 질의를 주기적으로 도는 워커가 부르기 때문이다. 한 회차가
     * 전부를 훑지 못해도 다음 회차가 이어 집는다.
     */
    List<UUID> findUserIdsWithHeldJobs(int limit);

    /** 붙잡아 둔 요청만 지운다. 호출자가 상태를 먼저 확인한다. */
    void deleteById(UUID id);

    Optional<InterpretationJob> findById(UUID id);

    /** 소유자까지 함께 확인한다. 다른 사용자의 잡이면 빈 값이다. */
    Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId);

    /**
     * {@code PENDING}인 잡 하나를 {@code RUNNING}으로 원자적으로 옮기고 시도 횟수를 올린다.
     *
     * <p>가져가지 못했으면 {@code false}다 — 큐가 같은 잡을 두 번 줬거나 워커가 여러 대라는 뜻이고,
     * 둘 다 정상이다. <b>워커를 별도 프로세스로 떼어내도 되는 근거가 이 한 줄이다.</b>
     */
    boolean claim(UUID id, Instant startedAt);

    /** 실패한 {@code RUNNING} 잡을 다시 {@code PENDING}으로 되돌린다. 이미 끝났으면 {@code false}. */
    boolean release(UUID id, String lastError);

    /**
     * 결과를 적고 {@code DONE}으로 고정한다. <b>적었는지를 돌려준다</b> -- {@code RUNNING}일 때만
     * 고치므로 0행이면 이 잡은 이미 다른 곳에서 끝난 것이다.
     *
     * <p>돌려주지 않던 시절에는 그것이 조용히 지나갔다. 스윕이 도는 시도를 {@code FAILED}로 고정해
     * 버리면, 실제로 끝내고 돌아온 워커의 이 호출이 아무 행도 고치지 못한 채 성공처럼 끝났다 --
     * 모델은 불렸고 제안도 저장됐는데 사용자는 실패했다고 들었다.
     */
    boolean finishDone(UUID id, UUID interpretationId, Instant finishedAt);

    /** 빈손으로 끝난 이유를 함께 적는다. 사용자 안내가 그 값을 근거로 갈린다. 적었는지를 돌려준다. */
    boolean finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt);

    /**
     * <b>사유를 함께 적는다.</b> {@code lastError}는 원인을 되짚기 위한 개발자용 원문이고,
     * {@code reason}은 화면이 안내를 가르는 값이다 — 둘은 읽는 사람이 다르다.
     */
    boolean finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt);

    /**
     * 기록 한 페이지. 출처가 {@code directSources} 중 하나이거나 상태가 {@code statusForOthers}인 잡을
     * 최신순으로 돌려준다 — 직접 넣은 것은 결과와 무관하게, 그 밖의 출처는 그 상태인 것만.
     *
     * <p>두 규칙을 한 질의로 합치는 이유는 페이징 때문이다. 질의를 나눠 메모리에서 섞으면 페이지
     * 경계에서 무엇이 잘렸는지 알 수 없어 커서를 만들 수 없다.
     *
     * <p>{@code afterId}가 {@code null}이면 첫 페이지다. 정렬과 커서 모두 id 기준인 것은 잡 id가
     * UUIDv7이라 값 자체가 시간순이고 유일하기 때문이다.
     */
    List<InterpretationJob> findHistoryPage(
            UUID userId,
            Collection<String> directSources,
            InterpretationJobStatus statusForOthers,
            UUID afterId,
            int limit);

    /**
     * AI 대화 한 페이지 — 이 사람이 {@code since} 이후에 만든 대화 턴({@link InterpretationJob#shownInConversation}). 새것부터.
     *
     * <p>어댑터는 이 판정을 SQL로 한다 — 턴을 가르는 조건이 {@link InterpretationJob#shownInConversation}과 같아야 한다.
     *
     * <p>{@code afterId}가 {@code null}이면 첫 페이지다. 정렬과 커서가 id인 이유는 {@link #findHistoryPage}와 같다.
     */
    List<InterpretationJob> findConversationPage(UUID userId, Instant since, UUID afterId, int limit);

    /**
     * 모임 방 턴 한 페이지 — 이 모임들에 붙은 연동 방에서 온 요청 중 <b>모임 제안을 낸 것</b>(첫 제안 id가 찬 것), {@code since} 이후,
     * 새것부터. 연동한 사람이 {@code hiddenOwners}(보는 사람과 차단 사이)이면 뺀다. 다시 보내기는 들지 않는다(2026-10-28 Q1).
     */
    List<InterpretationJob> findTeamRoomPage(
            Collection<UUID> teamIds, Collection<UUID> hiddenOwners, Instant since, UUID afterId, int limit);

    /**
     * 그 해석들 중 하나를 결과로 가리키는 잡. 확정된 일정이 어느 메시지에서 나왔는지 되짚을 때 쓴다.
     *
     * <p>id를 목록으로 받는 이유는 {@code interpretation_id}가 묶음의 첫 제안만 가리키기 때문이다.
     * 사진 한 장에서 나온 다섯 건 중 셋째를 수락해도 같은 잡에 닿아야 한다.
     */
    Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(UUID userId, Collection<UUID> interpretationIds);

    /**
     * 주어진 잡들 중 <b>이미 재시도된 것</b>의 id. 재시도는 요청당 한 번뿐이므로 목록이 재시도 버튼을
     * 보일지 정하려면 이것이 필요하다.
     *
     * <p><b>빈손으로 끝난 재시도({@code NO_SCHEDULE}, {@code FAILED})는 세지 않는다.</b> 아무것도
     * 얻지 못한 시도가 한 번뿐인 기회를 태우면, 사용자는 결과도 없고 다시 물어볼 길도 잃는다. 힌트를
     * 새로 적는 것은 새 입력이므로 다시 보낼 수 있어야 한다. 아직 도는 중인 재시도는 센다 — 같은 잡을
     * 두 번 실어 보내지 않기 위해서다.
     *
     * <p>목록 한 페이지분을 한 번에 묻는다 — 요청마다 세면 기록 한 번이 N+1이다.
     */
    Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds);

    /**
     * 사진에서 다 만들지 못한 데의 기준을 적는다(사진 이어 찾기, 2026-11-02) — 실행 중인 잡만 고친다. 끝을 적기({@link #finishDone}) 전에 부른다.
     * 적었는지를 돌려준다.
     */
    boolean recordContinueAfter(UUID id, Instant continueAfter);

    /**
     * 이 요청을 이어 찾은 요청이 있는지 — 붙잡힌 것·기다리는 것·더 찾지 못하고 끝난 것도 한 번 이은 것이다. <b>실패({@code FAILED})로 끝난
     * 것만 자리를 비운다</b> — 아무것도 읽지 못한 이어 찾기가 버튼까지 없애지 않게. 한 요청은 한 번만 이어 찾는다. 판정의 마지막은 유일 색인이다.
     */
    boolean hasContinuation(UUID requestId);

    /** 주어진 잡들 중 이미 이어 찾은 것의 id({@link #hasContinuation}과 같은 범위). 대화 한 페이지분을 한 번에 묻는다 — 턴마다 물으면 N+1이다. */
    Set<UUID> findContinued(UUID userId, Collection<UUID> jobIds);

    /**
     * 큐에서 유실된 것으로 보이는 {@code PENDING} 잡.
     *
     * <p><b>기준은 만든 때가 아니라 큐에 들어간 때다.</b> 보관함에서 방금 푼 요청은 만든 때가 지난달
     * 그대로라, 그것으로 재면 풀자마자 "유실됐다"로 보여 스윕이 매 회차 다시 싣는다. 같은 이유로
     * 만료 조회가 먼저 {@code queued_at}으로 옮겨졌는데({@code V20260903_0500}) 이쪽이 함께 가지
     * 않았다.
     */
    List<UUID> findStalePending(Instant queuedBefore, int limit);

    /** 워커가 죽은 것으로 보이는 {@code RUNNING} 잡. */
    List<UUID> findStaleRunning(Instant startedBefore, int limit);

    /**
     * 재시도 한도를 넘긴 잡을 {@code FAILED}로 고정하고 <b>고정된 잡을 돌려준다.</b>
     *
     * <p>개수가 아니라 잡을 돌려주는 이유는 <b>알려야 하기 때문이다.</b> 이 경로로 죽은 잡은 사건이
     * 나가지 않아서, 화면이 "분석 중"에 멈춘 채 사용자가 직접 새로고침하기 전까지 끝났다는 사실조차
     * 닿지 않았다.
     *
     * <p><b>돌고 있는 시도는 건드리지 않는다.</b> 시도 한도는 "다 썼다"는 뜻이지 "마지막 것을 지금
     * 끊어도 된다"는 뜻이 아니다. 선점이 시도 횟수를 같은 문장에서 올리므로, 상태를 가리지 않으면
     * 마지막으로 허용된 시도가 <b>선점되는 순간</b> 조건에 걸려 죽었다 -- 그 뒤에 도착한 성공 결과는
     * {@code RUNNING}이 아니게 된 잡을 고치지 못해 조용히 버려졌다. 워커가 죽어 멈춰 선 잡은
     * {@code findStaleRunning}이 {@code PENDING}으로 되돌리므로 다음 회차에 여기로 온다.
     */
    List<InterpretationJob> failExhausted(int maxAttempts, Instant finishedAt, int limit);

    /**
     * 만들어진 지 오래됐는데 아직 끝나지 않은 잡을 {@code FAILED}로 고정하고 돌려준다.
     * <b>한 건에 허용한 시간을 넘긴 것들이다.</b>
     *
     * <p>시도 횟수와 별개로 보는 이유는 사용자가 기다리는 것이 시도가 아니라 <b>시간</b>이기
     * 때문이다 — 5분 타임아웃을 세 번 재시도하면 사용자는 15분을 아무 소식 없이 기다린다.
     * 남은 시도가 있어도 여기서 끝낸다.
     *
     * <p>{@code PENDING}과 {@code RUNNING}을 함께 본다. 큐에 실리지도 못한 채 예산을 태운 잡도
     * 사용자에게는 똑같이 "안 끝난 것"이다.
     */
    List<InterpretationJob> failExpired(Instant queuedBefore, Instant finishedAt, int limit);
}
