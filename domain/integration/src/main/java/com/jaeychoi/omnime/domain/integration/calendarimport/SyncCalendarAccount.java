package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLink;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkDraft;
import com.jaeychoi.omnime.domain.integration.calendar.CalendarSyncLinkRepository;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarAccountNotFoundException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.CalendarCredentialsRejectedException;
import com.jaeychoi.omnime.domain.integration.calendarimport.exception.ExternalCalendarUnavailableException;
import com.jaeychoi.omnime.support.common.DomainException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 가져오기 계정 하나를 원본에 맞춘다. 원본에 새로 생긴 이벤트는 일정으로 만들고, 바뀐 것은 따라 고치고,
 * 사라지거나 취소된 것은 지운다. 방향은 원본 → Omnime 하나뿐이다.
 *
 * <p>대응은 {@code calendar_sync_links}가 든다. 애플 캘린더 동기화가 앱에서 쓰던 그 표를 서버가 직접
 * 쓴다 — 외부 이벤트 id(CalDAV 리소스 주소)와 우리 일정, 마지막으로 본 버전(etag)을 적는다. OAuth 연결이 없으므로
 * {@code connectionId}는 비어 있고, 캘린더 주소를 {@code externalCalendarId}에 적는다.
 *
 * <p><b>원본의 이벤트를 전부 읽어 전부 대조한다.</b> 기간으로 잘라 읽으면 기간 밖으로 밀려난 예약과
 * 지워진 예약을 가를 수 없다. 예약 캘린더 하나의 이벤트는 많아야 수백 건이다.
 *
 * <p>계정 하나를 둘이 동시에 맞추지 않는다. 주기 워커와 "지금 가져오기"가 겹치면 같은 이벤트를 둘 다
 * 새것으로 보고 일정을 하나씩 만든다. 집지 못하면 기다리지 않고 지금 상태를 돌려준다 — 다른 쪽이 이미
 * 맞추는 중이다.
 */
@Slf4j
@RequiredArgsConstructor
public class SyncCalendarAccount {

    private final CalendarAccountRepository accounts;
    private final CalendarSyncLinkRepository links;
    private final ExternalCalendarReader reader;
    private final ImportedEventWriter writer;

    /**
     * 집은 것이 살아 있는 시간. 계정 하나를 맞추는 데 걸리는 시간(제공자 왕복 한두 번과 바뀐 건수만큼의
     * 쓰기)보다 넉넉해야 하고, 집은 쪽이 죽었을 때 다음 회차가 이어받을 만큼 짧아야 한다.
     */
    private final Duration claimTtl;

    /**
     * 사용자가 "지금 가져오기"를 눌러도 이 간격 안에 이미 맞췄으면 다시 부르지 않는다. 버튼을 연달아 누르는
     * 것이 그대로 제공자 왕복이 되면 우리 서버 주소가 네이버에 두들기는 쪽으로 보인다.
     */
    private final Duration manualCooldown;

    /**
     * 처음 가져올 때 얼마나 지난 예약까지 가져오는지. 연결하는 순간 몇 년 치 지난 예약이 달력에 쏟아지지
     * 않게 하면서, 방금 다녀온 예약은 볼 수 있게 한다. <b>새로 가져올지만 정한다</b> — 이미 가져온 예약은
     * 날짜가 지나도 남고, 원본에서 사라졌는지는 기간과 무관하게 전부와 대조한다.
     */
    private final Duration lookback;

    private final Clock clock;

    /** 사용자가 부르는 입구. 방금 맞췄으면 지금 상태를 그대로 돌려준다. */
    public CalendarAccount syncNow(UUID userId, String providerKey) {
        CalendarAccount account = accounts.findByUserIdAndProviderKey(userId, providerKey)
                .orElseThrow(() -> new CalendarAccountNotFoundException(providerKey));
        Instant now = clock.instant();
        boolean justSynced =
                account.lastSyncedAt() != null && account.lastSyncedAt().isAfter(now.minus(manualCooldown));
        if (justSynced && account.status() == CalendarAccountStatus.CONNECTED) {
            return account;
        }
        return sync(account);
    }

    /**
     * 맞춘 뒤의 계정을 돌려준다. 자격이 거절됐으면 재연결이 필요한 상태로 저장하고 그것을 돌려준다 —
     * 실패가 아니라 결말이다. 원본에 닿지 못했으면 {@link ExternalCalendarUnavailableException}이 올라가고
     * 아무것도 바뀌지 않는다.
     */
    public CalendarAccount sync(CalendarAccount account) {
        Instant now = clock.instant();
        if (!accounts.tryClaim(account.id(), now, now.plus(claimTtl))) {
            return account;
        }
        try {
            return syncClaimed(account, now);
        } finally {
            accounts.release(account.id());
        }
    }

    private CalendarAccount syncClaimed(CalendarAccount account, Instant now) {
        try {
            return syncWithRemote(account, now);
        } catch (CalendarCredentialsRejectedException rejected) {
            log.info("calendar import credentials rejected: accountId={}", account.id());
            return accounts.markNeedsReconnect(account.id()).orElse(account.needingReconnect());
        }
    }

    /**
     * 주소와 버전을 먼저 받아 대조하고, <b>새로 생겼거나 바뀐 것만</b> 본문을 받는다. 30분마다 예약 전부의
     * 본문을 다시 받지 않는다.
     */
    private CalendarAccount syncWithRemote(CalendarAccount account, Instant now) {
        Map<String, String> remote = new LinkedHashMap<>();
        for (RemoteEventVersion version :
                reader.versions(account.providerKey(), account.credentials(), account.calendarUrl())) {
            remote.putIfAbsent(version.id(), version.version());
        }

        Map<String, CalendarSyncLink> known = new LinkedHashMap<>();
        for (CalendarSyncLink link : links.findAllByUserIdAndProviderKey(account.userId(), account.providerKey())) {
            known.put(link.externalEventId(), link);
        }

        Map<String, String> skipped = accounts.findSkippedEvents(account.id());
        List<String> stale = remote.entrySet().stream()
                .filter(entry -> {
                    CalendarSyncLink link = known.get(entry.getKey());
                    String seen = link != null ? link.remoteVersion() : skipped.get(entry.getKey());
                    return !entry.getValue().equals(seen);
                })
                .map(Map.Entry::getKey)
                .toList();
        Set<String> staleIds = new HashSet<>(stale);
        List<RemoteEvent> fetched = stale.isEmpty()
                ? List.of()
                : reader.events(account.providerKey(), account.credentials(), account.calendarUrl(), stale);

        // 아직 원본에 있고 여전히 가져오지 않은 것만 기억을 이어 간다. 이번에 다시 본 것은 아래에서 새로 판정한다.
        Map<String, String> stillSkipped = new LinkedHashMap<>();
        skipped.forEach((id, version) -> {
            if (remote.containsKey(id) && !known.containsKey(id) && !staleIds.contains(id)) {
                stillSkipped.put(id, version);
            }
        });
        Instant cutoff = now.minus(lookback);

        List<CalendarSyncLinkDraft> changed = new ArrayList<>();
        List<UUID> gone = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (RemoteEvent event : fetched) {
            if (!remote.containsKey(event.id()) || !seen.add(event.id())) {
                continue;
            }
            CalendarSyncLink link = known.get(event.id());
            if (event.cancelled()) {
                // 취소 표시만 남긴 예약. 있던 일정은 지우고, 처음 보는 것이면 만들지 않는다.
                if (link != null) {
                    writer.delete(account.userId(), link.scheduleId());
                    gone.add(link.id());
                } else {
                    stillSkipped.put(event.id(), remote.get(event.id()));
                }
                continue;
            }
            // 목록이 준 버전을 적는다. 다음 회차가 비교하는 것이 그 값이다.
            String version = remote.get(event.id());
            if (link == null && endsBefore(event, cutoff)) {
                stillSkipped.put(event.id(), version);
                continue;
            }
            try {
                UUID scheduleId = link == null ? create(account, event) : follow(account, link, event);
                changed.add(
                        new CalendarSyncLinkDraft(null, account.calendarUrl(), event.id(), scheduleId, version, null));
            } catch (DomainException rejected) {
                // 일정 모델이 받지 않는 이벤트(끝이 시작보다 앞서는 등) 하나 때문에 나머지 예약까지 못
                // 가져오면 안 된다. 대응표에 적지 않으므로 원본이 고쳐지면 다음 회차가 다시 시도한다.
                log.warn(
                        "calendar import skipped an event: accountId={} reason={}",
                        account.id(),
                        rejected.getClass().getSimpleName());
            }
        }

        // 목록에 없는 링크는 원본에서 사라진 이벤트다.
        for (CalendarSyncLink link : known.values()) {
            if (!remote.containsKey(link.externalEventId())) {
                writer.delete(account.userId(), link.scheduleId());
                gone.add(link.id());
            }
        }

        if (!stillSkipped.equals(skipped)) {
            accounts.replaceSkippedEvents(account.id(), stillSkipped);
        }
        links.upsertAll(changed.stream()
                .map(draft -> CalendarSyncLink.of(account.userId(), account.providerKey(), draft, now))
                .toList());
        links.deleteAllByUserIdAndIdIn(account.userId(), gone);
        if (!changed.isEmpty() || !gone.isEmpty()) {
            log.info(
                    "calendar import synced: accountId={} changed={} removed={}",
                    account.id(),
                    changed.size(),
                    gone.size());
        }
        return accounts.markSynced(account.id(), now).orElseGet(() -> disconnectedMeanwhile(account));
    }

    /**
     * 맞추는 사이에 사용자가 연결을 끊었다. 끊기가 지운 뒤에 이 동기화가 만든 일정이 남아 있을 수 있고,
     * 읽기 전용이라 사용자는 그것을 지울 수 없다. 끊기가 한 정리를 한 번 더 한다.
     */
    private CalendarAccount disconnectedMeanwhile(CalendarAccount account) {
        writer.deleteAll(account.userId(), account.providerKey());
        links.deleteAllByUserIdAndProviderKey(account.userId(), account.providerKey());
        return account;
    }

    /** 끝난 시각으로 본다. 여러 날에 걸친 예약은 시작이 기준보다 앞서도 아직 끝나지 않았을 수 있다. */
    private static boolean endsBefore(RemoteEvent event, Instant cutoff) {
        OffsetDateTime end = event.endAt() != null ? event.endAt() : event.startAt();
        return end.toInstant().isBefore(cutoff);
    }

    private UUID create(CalendarAccount account, RemoteEvent event) {
        return writer.create(account.userId(), event, account.origin());
    }

    /** 대응하던 일정이 그 사이 사라졌으면(탈퇴 정리·수동 삭제 등) 새로 만든다. 원본에는 아직 있다. */
    private UUID follow(CalendarAccount account, CalendarSyncLink link, RemoteEvent event) {
        Optional<UUID> updated = writer.update(account.userId(), link.scheduleId(), event, account.origin());
        return updated.orElseGet(() -> create(account, event));
    }
}
