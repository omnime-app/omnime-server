package com.jaeychoi.omnime.app.api.worker;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import jakarta.annotation.PostConstruct;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEvent;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventSubscriber;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationEventType;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.view.CalendarViewRepository;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 해석이 끝나면 그 사람에게 푸시로 알린다. {@code domain:interpretation}과 {@code domain:notification}을
 * 엮는 유일한 지점이고, 두 모듈은 서로를 알지 못한다.
 *
 * <p><b>{@code INTERPRETATION_COMPLETED} 하나만 듣는다.</b> 제안마다 나가는
 * {@code proposal.created}는 사진 한 장에서 일정 셋을 찾으면 세 번 나가는데, 그것은 화면을 갱신하라는
 * 신호이지 사람을 부르는 소식이 아니다. 완료 사건은 성공·빈손·실패 어느 길로 끝나도 잡당 정확히 한 번
 * 나가므로, 무엇을 한 통으로 볼지가 여기서 저절로 정해진다.
 *
 * <p>사건에는 본문이 없어서 잡을 다시 읽는다. 무엇이라고 알릴지는 <b>끝난 상태</b>가 정하고, 그 값은
 * 발행 직전에 이미 저장돼 있다.
 *
 * <p><b>연동에서 흘러들어온 잡담은 알리지 않는다.</b> 메신저를 물리면 빈손으로 끝나는 잡이 대다수라,
 * 그것까지 보내면 사용자는 하루 종일 "일정을 찾지 못했어요"를 받는다. 사용자가 스스로 보낸 요청은
 * 반대다 — 기다리는 사람이 있으므로 빈손도 결과다.
 *
 * <p>{@code worker} 패키지에 있지만 {@code omnime.worker.enabled}로 끄지 않는다. 이 구독은 워커가 아니라
 * <b>발송이 나가는 프로세스</b>에 있어야 하고, 워커를 떼어낸 뒤 양쪽이 함께 구독하더라도 발송 원장이
 * 한 통만 통과시킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterpretationResultPushNotifier {

    private final InterpretationEventSubscriber events;
    private final InterpretationJobRepository jobs;
    private final SendPushNotification sendPush;
    /** 제안 없이 끝난 DONE이 달력에 물은 말의 답인지, 대화에서 카드를 닫기만 한 것인지 가른다. */
    private final CalendarViewRepository views;

    @PostConstruct
    void start() {
        events.subscribe(this::notifyOf);
    }

    /**
     * 사건 하나를 알림으로 옮긴다.
     *
     * <p>여기서 예외를 올리면 구독 자체가 세워져 그다음 사건이 전부 조용해진다. 알림 한 통을 놓치는
     * 것과 알림이 통째로 멈추는 것은 크기가 다르다.
     */
    void notifyOf(InterpretationEvent event) {
        if (event.type() != InterpretationEventType.INTERPRETATION_COMPLETED || event.jobId() == null) {
            return;
        }
        try {
            jobs.findById(event.jobId()).ifPresent(job -> send(job, event));
        } catch (RuntimeException unavailable) {
            log.warn("interpretation result push skipped: {}", unavailable.toString());
        }
    }

    private void send(InterpretationJob job, InterpretationEvent event) {
        NotificationCategory category = categoryOf(job);
        copyFor(job, category)
                .ifPresent(copy -> sendPush.send(
                        job.userId(),
                        category,
                        NotificationKey.interpretationResult(category, job.id()),
                        new PushNotification(copy.title(), copy.body(), payload(event))));
    }

    /**
     * 연동에서 흘러들어온 것인가, 사용자가 스스로 보낸 것인가.
     *
     * <p>열거할 수 있는 쪽이 후자뿐이라 물음이 그쪽으로 향한다 — 제공자는 서버가 들고 있는 데이터라
     * 목록이 늘어나고, 여기 적어 두면 새 제공자가 붙는 날 이 파일도 함께 고쳐야 한다.
     */
    private static NotificationCategory categoryOf(InterpretationJob job) {
        return InterpretationSource.userSubmittedValues().contains(job.inputSource())
                ? NotificationCategory.REQUESTED_ANALYSIS
                : NotificationCategory.CONNECTED_SOURCE;
    }

    /**
     * 무엇이라고 알릴지. <b>비어 있으면 알리지 않는다.</b>
     *
     * <p>찾은 것이 있을 때 "확인해 주세요"라고 쓰지 않는다. 자동 확정이 켜져 있으면 사용자가 할 일이
     * 이미 없는데, 그 둘을 가르려면 제안 상태까지 읽어야 한다. 양쪽에 다 맞는 말을 쓰는 편이 없는
     * 할 일을 만들어 내는 것보다 낫다.
     */
    private Optional<Copy> copyFor(InterpretationJob job, NotificationCategory category) {
        if (job.purpose() == InterpretationPurpose.SPLIT_STEPS) {
            return splitStepsCopyFor(job);
        }
        if (job.purpose() == InterpretationPurpose.ANALYZE) {
            return analysisCopyFor(job);
        }
        boolean connected = category == NotificationCategory.CONNECTED_SOURCE;
        // 제안도 보기의 답도 없는 DONE은 대화에서 대기 카드를 닫기만 한 턴이다("그거 넣지 마"). 사용자가 대화 안에서 직접 한 일이라
        // 알릴 것이 없다 — 보기의 답 문구("물어보신 일정을 찾아봤어요")를 보내면 묻지도 않은 것을 찾았다고 말한다. 끝난 상태만으로는 셋을
        // 가를 수 없어 보기의 답이 남았는지를 읽는다. 답은 잡을 끝내기 전에 남으므로 완료 사건이 나갈 때 이미 있다.
        if (job.status() == InterpretationJobStatus.DONE
                && job.interpretationId() == null
                && !connected
                && !views.answered(job.id())) {
            return Optional.empty();
        }
        return switch (job.status()) {
                // 제안 없이 끝난 DONE은 달력에 물은 말의 답뿐이다(맞은 일정이 없어도 답이다). "일정을 찾았어요"라고 하면 0개일 때 틀린
                // 말이 된다 — 한 일을 그대로 말하고, 결과는 AI 화면에서 본다(2026-09-28 결정).
            case DONE -> Optional.of(
                    connected
                            ? new Copy("새로운 일정을 찾았어요", "연동한 대화에서 일정을 찾았어요.")
                            : job.interpretationId() == null
                                    ? new Copy("분석이 끝났어요", "물어보신 일정을 찾아봤어요.")
                                    : new Copy("분석이 끝났어요", "보내신 내용에서 일정을 찾았어요."));
            case NO_SCHEDULE -> connected
                    ? Optional.empty()
                    : Optional.of(new Copy("분석이 끝났어요", "보내신 내용에서 일정을 찾지 못했어요."));
            case FAILED -> connected ? Optional.empty() : Optional.of(new Copy("분석을 마치지 못했어요", "잠시 후 다시 시도해 주세요."));
            case PENDING, RUNNING, HELD, WAITING -> Optional.empty();
        };
    }

    /**
     * 하위 작업으로 나눈 잡의 알림.
     *
     * <p><b>한 일을 그대로 말한다.</b> 사용자가 부탁한 것은 "메모를 나눠 달라"이지 "일정을 찾아
     * 달라"가 아닌데, 해석 잡의 문구를 그대로 쓰면 "보내신 내용에서 일정을 찾았어요"가 뜬다. 무엇을
     * 부탁했는지와 무엇을 받았는지가 어긋나면 사용자는 엉뚱한 것이 만들어진 줄 안다.
     *
     * <p>연동에서 흘러들어오는 일이 없다 — 이 잡은 사용자가 일정을 열어 눌러야만 생긴다.
     */
    /**
     * 일정 하나를 분석한 잡의 알림. 하위 작업 나누기와 같은 까닭으로 한 일을 그대로 말한다 — 부탁한 것은 "이 일정을 봐 달라"다.
     * 사용자가 일정을 열어 눌러야만 생긴다.
     */
    private static Optional<Copy> analysisCopyFor(InterpretationJob job) {
        return switch (job.status()) {
            case DONE -> Optional.of(new Copy("분석이 끝났어요", "제안을 확인하고 반영할 것을 골라 주세요."));
            case NO_SCHEDULE -> Optional.of(new Copy("분석이 끝났어요", "이 일정에서 제안할 것을 찾지 못했어요."));
            case FAILED -> Optional.of(new Copy("분석을 마치지 못했어요", "잠시 후 다시 시도해 주세요."));
            case PENDING, RUNNING, HELD, WAITING -> Optional.empty();
        };
    }

    private static Optional<Copy> splitStepsCopyFor(InterpretationJob job) {
        return switch (job.status()) {
            case DONE -> Optional.of(new Copy("하위 작업으로 나눴어요", "확인하고 추가할 것을 골라 주세요."));
            case NO_SCHEDULE -> Optional.of(new Copy("나눌 것을 찾지 못했어요", "메모에서 나눌 만한 것을 찾지 못했어요."));
            case FAILED -> Optional.of(new Copy("나누지 못했어요", "잠시 후 다시 시도해 주세요."));
            case PENDING, RUNNING, HELD, WAITING -> Optional.empty();
        };
    }

    /**
     * 앱이 눌렀을 때 어디로 갈지 정하는 값. <b>SSE가 싣는 것과 같은 이름을 쓴다</b> — 같은 사건이
     * 경로에 따라 다른 모양으로 도착하면 앱은 그것을 두 번 배워야 한다.
     *
     * <p>본문은 싣지 않는다. 알림은 잠긴 화면에도 뜨고, 받은 쪽이 자기 권한으로 다시 조회하면 된다.
     */
    private static Map<String, String> payload(InterpretationEvent event) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("type", event.type().wireName());
        data.put("jobId", event.jobId().toString());
        if (event.interpretationId() != null) {
            data.put("interpretationId", event.interpretationId().toString());
        }
        return data;
    }

    private record Copy(String title, String body) {}
}
