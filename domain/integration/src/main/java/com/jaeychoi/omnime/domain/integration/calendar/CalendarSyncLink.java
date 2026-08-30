package com.jaeychoi.omnime.domain.integration.calendar;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 외부 캘린더의 일정 하나와 우리 일정 하나가 같은 것이라는 기록. 지금까지 기기 로컬에 있던 대응표를
 * 서버가 소유해서 재설치·기기 교체에도 살아남게 하고, 같은 계정의 두 기기가 같은 대응을 보게 한다.
 *
 * <p><b>제공자 중립이다.</b> 지금 붙는 것은 애플 로컬 캘린더뿐이지만 구글·아웃룩을 서버가 직접
 * 동기화할 때도 같은 모델을 쓴다. 애플에만 있는 개념을 필드 이름에 넣지 않는다.
 *
 * <p>{@code remoteVersion}은 {@code contentHash}가 아니다. 애플 로컬 캘린더는 변경 표시를 주지 않아
 * 앱이 내용 해시를 떠서 넣지만, 구글과 CalDAV는 {@code etag}를 준다. 셋 다 하는 일은 같다 —
 * "지난번에 본 그 버전인가"를 문자열 하나로 비교한다. 이름이 구현을 박제하면 구글을 붙일 때 "해시
 * 칼럼에 etag를 넣는" 코드가 되고, 다음 사람은 그게 버그인지 의도인지 알 수 없다.
 *
 * <p>{@code connectionId}는 비어 있을 수 있고, 그것은 <b>OAuth 연결이 없는 제공자</b>라는 뜻이다.
 * 애플 로컬 캘린더는 기기가 EventKit으로 읽으므로 서버가 들고 있을 토큰이 없다. 구글은 서버가
 * {@code integration_connections}의 토큰으로 읽는다. "누가 읽는가"의 차이이고, 링크는 그 차이를
 * 몰라도 된다.
 *
 * <p>충돌 해결 규칙·삭제 전파 여부·동기화 주기는 여기 없다. 제공자마다 다르고 지금 정하면 애플
 * 하나만 보고 정하는 것이 된다. 링크는 "같은 것이고 마지막으로 본 버전은 이것"까지만 기록한다.
 */
public record CalendarSyncLink(
        UUID id,
        UUID userId,
        String providerKey,
        UUID connectionId,
        String externalCalendarId,
        String externalEventId,
        UUID scheduleId,
        String remoteVersion,
        Instant remoteUpdatedAt,
        Instant lastSyncedAt) {

    /**
     * {@code syncedAt}은 서버 시각이다. 기기 시각을 그대로 받으면 시계가 틀어진 기기가 "언제 마지막으로
     * 맞췄는가"를 미래나 과거로 밀어 넣는다.
     *
     * <p>여기서 만드는 id는 <b>새 행일 때만</b> 쓰인다. 저장은 {@code (userId, providerKey,
     * externalEventId)}로 충돌을 판정하는 upsert라, 이미 있는 링크에는 저장된 id가 그대로 남는다 —
     * 앱이 들고 있던 id가 동기화 한 번에 바뀌면 지울 대상을 가리킬 수 없다.
     */
    public static CalendarSyncLink of(UUID userId, String providerKey, CalendarSyncLinkDraft draft, Instant syncedAt) {
        return new CalendarSyncLink(
                UuidV7.generate(),
                userId,
                providerKey,
                draft.connectionId(),
                draft.externalCalendarId(),
                draft.externalEventId(),
                draft.scheduleId(),
                draft.remoteVersion(),
                draft.remoteUpdatedAt(),
                syncedAt);
    }
}
