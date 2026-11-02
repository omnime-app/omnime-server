package com.jaeychoi.omnime.domain.assistant.tool;

import java.net.URI;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 이번 턴에 앞 사진 보기({@code view_photos})로 꺼낸 사진. 사람이 이번 말에 올린 사진({@link ToolContext#images})과 따로 모으고, 모델을 부를
 * 때마다 둘을 이어 붙여 싣는다 — 꺼낸 다음 부르기부터 보인다. 턴마다 새로 만들고 맡긴 에이전트와 함께 쓴다(맡긴 쪽이 꺼낸 사진을 맡은 쪽도
 * 본다).
 *
 * <p>읽기 주소는 곧 만료되므로 대화에는 남기지 않는다 — 다음 턴에 다시 보려면 다시 꺼낸다.
 */
public final class TurnPhotos {
    /** 한 턴에 꺼낼 수 있는 사진 수. 한 요청의 사진 상한과 같은 크기라 두 번이면 넘지 않는다. */
    public static final int MAX = 20;

    private final List<URI> added = new CopyOnWriteArrayList<>();

    /** @return 더한 수 — 상한에 닿으면 남는 자리만큼만 더한다 */
    public synchronized int add(List<URI> photos) {
        int room = Math.max(0, MAX - added.size());
        List<URI> taken = photos.subList(0, Math.min(room, photos.size()));
        added.addAll(taken);
        return taken.size();
    }

    public List<URI> added() {
        return List.copyOf(added);
    }
}
