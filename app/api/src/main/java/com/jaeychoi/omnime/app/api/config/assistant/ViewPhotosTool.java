package com.jaeychoi.omnime.app.api.config.assistant;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.asset.AssetNotFoundException;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationImage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationImageResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;

import lombok.RequiredArgsConstructor;

/**
 * 앞 사진 보기 — 회원이 앞 턴에 보낸 사진을 이 턴에 다시 본다(기획 omni-multiturn-context 2026-11-02, "모델이 꺼내 보게" 사용자 결정).
 * 사진은 보낸 턴에만 붙고 대화에는 남지 않아, "아까 보낸 사진에서 OO반만"이 "사진이 안 보여요"로 끝났다(실측 25번).
 *
 * <p><b>무엇을 꺼낼지 서버가 정한다.</b> 모델이 주는 것은 이 도구가 내준 참조(ph1)뿐이고, 참조가 없으면 가장 최근 사진 요청이다. 그 요청은
 * <b>지금 사람의 것</b>이어야 하고({@code findByIdAndUserId}), {@value #WINDOW_HOURS}시간 안에 보낸 것이어야 하며, 사진이 남아 있고 올리기를
 * 마친 것이어야 한다([남은 일정 찾기]와 같은 검사, {@link InterpretationImageResolver}). 메신저 방에서 온 요청은 남의 사진이라 꺼내지 않는다.
 *
 * <p>꺼낸 사진은 이번 턴의 사진 목록에 더해져({@link com.jaeychoi.omnime.domain.assistant.tool.TurnPhotos}) 다음 모델 부르기부터
 * 회원 말에 {@code photo N}으로 붙는다. 맡긴 에이전트도 같은 목록을 본다.
 */
@RequiredArgsConstructor
public final class ViewPhotosTool implements AgentTool {
    /** 꺼낼 수 있는 앞 사진의 범위(Q3, 2026-11-02 사용자: 48시간). 이어 갈지는 앞문이 정하고, 여기는 상한이다. */
    static final long WINDOW_HOURS = 48;

    /** 고를 수 있게 함께 알려 주는 다른 사진 요청 수. */
    static final int OTHERS = 5;

    private static final int SCAN = 30;

    private static final ToolSpec SPEC = new ToolSpec(
            "view_photos",
            "See again the photos the user sent in an earlier message (within 48 hours). Photos are attached only to the"
                    + " message they came with, so call this before reading them in a later turn. Without photos, the"
                    + " latest set. The photos are added after this call as photo N; the result lists other sets as refs.",
            List.of(ToolParam.optionalRef(
                    "photos", AssistantKinds.PHOTOS, "a photo set ref such as ph1 from an earlier view_photos result")),
            "앞 사진 보는 중");

    private final InterpretationJobRepository jobs;
    private final InterpretationImageResolver images;
    private final Clock clock;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        Instant now = clock.instant();
        List<InterpretationJob> sets = recentSets(me, context.requestId(), now);
        Optional<InterpretationJob> picked = input.optionalRef("photos")
                .flatMap(id -> jobs.findByIdAndUserId(id, me))
                .filter(job -> withinWindow(job, now) && hasOwnPhotos(job))
                .or(() -> sets.stream().findFirst());
        if (picked.isEmpty()) {
            return ToolOutput.note("not_found", "NO_EARLIER_PHOTOS");
        }
        InterpretationJob job = picked.get();
        List<URI> urls;
        try {
            urls = images.resolve(me, job.objectKeys()).stream()
                    .map(InterpretationImage::url)
                    .toList();
        } catch (AssetNotFoundException gone) {
            return ToolOutput.note("not_found", "PHOTOS_GONE");
        }
        int first = context.allImages().size() + 1;
        int added = context.photos().add(urls);
        if (added == 0) {
            return ToolOutput.note("not_added", "TOO_MANY_PHOTOS");
        }
        List<ToolEntity> entities = new ArrayList<>();
        entities.add(entityOf(job, now, "photo " + first + (added > 1 ? "-" + (first + added - 1) : "")));
        sets.stream()
                .filter(other -> !other.id().equals(job.id()))
                .limit(OTHERS)
                .forEach(other -> entities.add(entityOf(other, now, null)));
        return ToolOutput.of(entities);
    }

    /** 이 사람이 범위 안에 보낸 사진 요청 — 새것부터. 지금 요청과 메신저 방 요청은 뺀다. */
    private List<InterpretationJob> recentSets(UUID me, Optional<UUID> current, Instant now) {
        Instant since = now.minus(Duration.ofHours(WINDOW_HOURS));
        return jobs.findConversationPage(me, since, null, SCAN).stream()
                .filter(job -> current.map(id -> !id.equals(job.id())).orElse(true))
                .filter(ViewPhotosTool::hasOwnPhotos)
                .toList();
    }

    private static boolean hasOwnPhotos(InterpretationJob job) {
        return !job.objectKeys().isEmpty() && job.roomOrigin() == null;
    }

    private static boolean withinWindow(InterpretationJob job, Instant now) {
        return job.createdAt() != null && !job.createdAt().isBefore(now.minus(Duration.ofHours(WINDOW_HOURS)));
    }

    private static ToolEntity entityOf(InterpretationJob job, Instant now, String attachedAs) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("count", job.objectKeys().size());
        fields.put("sent", agoOf(Duration.between(job.createdAt(), now)));
        if (attachedAs != null) {
            fields.put("attached_as", attachedAs);
        }
        return new ToolEntity(AssistantKinds.PHOTOS, job.id(), fields);
    }

    /** "3시간 전"처럼 — 모델이 어느 사진인지 고를 때 쓴다. */
    static String agoOf(Duration ago) {
        long minutes = Math.max(0, ago.toMinutes());
        if (minutes < 60) {
            return minutes + " minutes ago";
        }
        long hours = minutes / 60;
        return hours < 24 ? hours + " hours ago" : hours / 24 + " days ago";
    }
}
