package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationNeedsReconsentException;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.extern.slf4j.Slf4j;

/**
 * 새 글을 알려 주지 않는 제공자(네이버 밴드)의 고른 방을 차례대로 읽어, 새 글과 고친 글을 보낼 상자에 넣는다.
 * 주기 워커가 부른다. 선별 대기열에 싣는 것은 {@link DispatchPolledMessages}가 따로 한다.
 *
 * <p><b>받기와 싣기를 나눈 이유는 제공자를 두 번 부르지 않기 위해서다.</b> 읽은 결과(보낼 글·지문·다음 차례)를
 * 한 트랜잭션으로 적고 나면 그 방은 다음 차례까지 다시 오르지 않는다. 싣다가 죽어도 상자에 남은 것부터
 * 이어 싣는다. 제공자를 다시 부르는 경우는 응답을 받고 적기 전에 죽었을 때 그 방 하나뿐이고, 지문이 같아
 * 결과도 같다.
 *
 * <p><b>무엇이 새 글인가.</b> 목록이 마지막으로 고친 순이라 위에서부터 읽으며 처음 보는 글이거나 지문이
 * 바뀐 글만 싣는다. 바뀌지 않은 글이 {@code stopAfterUnchanged}개 이어지면 그 아래는 볼 것이 없다.
 * 처음 보는 방은 싣지 않고 첫 쪽의 지문만 적는다 — 연결하기 전의 글은 가져오지 않는다.
 *
 * <p>여러 대가 동시에 돌아도 된다. 방은 DB에서 집고 들어가므로 둘이 같은 방을 읽지 않는다.
 */
@Slf4j
public class PollDueRooms {

    private final Map<String, RoomPostReader> readers;
    private final PolledRoomRepository rooms;
    private final IntegrationConnectionRepository connections;
    private final RefreshIntegrationConnection refresh;
    private final IntegrationPollCadence cadence;
    private final Settings settings;
    private final Clock clock;

    /**
     * @param batchSize 한 회차에 집는 방 수. 넘친 것은 다음 회차가 오래 기다린 순으로 집는다
     * @param claimTtl 집어 두는 시간. 한 방을 읽는 시간보다 넉넉하고, 집은 쪽이 죽었을 때 곧 이어받을 만큼 짧다
     * @param maxPages 한 방에서 읽는 쪽 수의 상한. 고친 글이 한꺼번에 몰려도 한 방이 회차를 붙들지 않게
     * @param stopAfterUnchanged 바뀌지 않은 글이 이만큼 이어지면 멈춘다
     * @param maxBackoff 실패가 이어질 때 다음 차례를 미루는 상한
     */
    public record Settings(
            int batchSize, Duration claimTtl, int maxPages, int stopAfterUnchanged, Duration maxBackoff) {}

    public PollDueRooms(
            List<RoomPostReader> readers,
            PolledRoomRepository rooms,
            IntegrationConnectionRepository connections,
            RefreshIntegrationConnection refresh,
            IntegrationPollCadence cadence,
            Settings settings,
            Clock clock) {
        Map<String, RoomPostReader> byProviderKey = new LinkedHashMap<>();
        readers.forEach(reader -> byProviderKey.put(reader.providerKey(), reader));
        this.readers = Map.copyOf(byProviderKey);
        this.rooms = rooms;
        this.connections = connections;
        this.refresh = refresh;
        this.cadence = cadence;
        this.settings = settings;
        this.clock = clock;
    }

    /** 실제로 읽은 방 수. */
    public int pollDue() {
        if (readers.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        List<PollTarget> due =
                rooms.claimDue(readers.keySet(), now, now.plus(settings.claimTtl()), settings.batchSize());
        int polled = 0;
        for (PollTarget target : due) {
            if (pollOne(target)) {
                polled++;
            }
        }
        return polled;
    }

    /**
     * 한 방의 실패가 나머지를 막으면 안 된다. {@code Error} 가운데 {@link VirtualMachineError}만 그대로 올린다.
     */
    private boolean pollOne(PollTarget target) {
        try {
            return poll(target);
        } catch (IntegrationAccessTokenRejectedException rejected) {
            markNeedsReconsent(target);
            rooms.release(target.connectionId(), target.externalRoomId());
            return false;
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            backOff(target, failure);
            return false;
        }
    }

    private boolean poll(PollTarget target) {
        Optional<IntegrationConnection> found = connections.findById(target.connectionId());
        Instant now = clock.instant();
        if (found.isEmpty() || found.get().statusAt(now) == IntegrationConnectionStatus.NEEDS_RECONSENT) {
            rooms.release(target.connectionId(), target.externalRoomId());
            return false;
        }
        IntegrationConnection connection;
        try {
            connection = refresh.ensureFreshAccessToken(found.get());
        } catch (IntegrationNeedsReconsentException needsReconsent) {
            // 갱신이 거절돼 연동은 이미 재동의 상태로 내려갔다. 앱이 안내한다.
            rooms.release(target.connectionId(), target.externalRoomId());
            return false;
        }

        RoomPostReader reader = readers.get(target.providerKey());
        Map<String, String> seen = rooms.fingerprints(target.connectionId(), target.externalRoomId());
        Map<String, String> fingerprints = new LinkedHashMap<>();
        List<PolledMessage> fetched = new ArrayList<>();
        int unchanged = 0;
        String cursor = null;
        // 처음 보는 방은 첫 쪽의 지문만 적는다. 그보다 아래의 옛 글은 고쳐지면 그때 맨 위로 올라온다.
        int pages = target.isFirstSight() ? 1 : settings.maxPages();
        pageLoop:
        for (int page = 0; page < pages; page++) {
            PolledPostPage read = reader.read(connection, target.externalRoomId(), cursor);
            for (PolledPost post : read.posts()) {
                String fingerprint = PostFingerprint.of(post.text());
                fingerprints.put(post.externalPostId(), fingerprint);
                if (fingerprint.equals(seen.get(post.externalPostId()))) {
                    if (++unchanged >= settings.stopAfterUnchanged()) {
                        break pageLoop;
                    }
                    continue;
                }
                unchanged = 0;
                // 사진만 올린 글은 읽을 글자가 없다. 지문만 적어 두고 싣지 않는다.
                if (!target.isFirstSight() && post.hasText()) {
                    fetched.add(new PolledMessage(
                            UuidV7.generate(),
                            target.connectionId(),
                            target.externalRoomId(),
                            PostFingerprint.messageId(post.externalPostId(), fingerprint),
                            post.text(),
                            // 수신 저장의 발생 시각은 비울 수 없다. 제공자가 올린 시각을 빠뜨렸으면 읽은 때로 적는다.
                            post.createdAt() != null ? post.createdAt() : now,
                            now));
                }
            }
            if (!read.hasNext()) {
                break;
            }
            cursor = read.nextCursor();
        }

        Instant next = now.plus(cadence.intervalFor(target.userId()));
        rooms.recordPoll(
                new PollResult(target.connectionId(), target.externalRoomId(), now, next, fingerprints, fetched));
        return true;
    }

    /**
     * 실패가 이어질수록 간격을 두 배씩 늘린다. 한도에 걸린 제공자를 1분마다 두들기면 한도만 더 깎이고, 한 방이
     * 계속 실패해도 다른 방의 차례를 빼앗지 않는다.
     */
    private void backOff(PollTarget target, Throwable failure) {
        int failures = target.failures() + 1;
        Duration interval = cadence.intervalFor(target.userId());
        Duration delay = interval.multipliedBy(1L << Math.min(failures, 20));
        if (delay.compareTo(settings.maxBackoff()) > 0) {
            delay = settings.maxBackoff();
        }
        log.warn(
                "room poll failed: connectionId={} failures={} retryIn={} reason={}",
                target.connectionId(),
                failures,
                delay,
                failure.toString());
        rooms.recordFailure(
                target.connectionId(),
                target.externalRoomId(),
                failures,
                clock.instant().plus(delay));
    }

    /** 다시 시도해도 같은 답이다. 연동을 다시 연결할 상태로 내리면 앱이 안내하고, 이 방은 더 오르지 않는다. */
    private void markNeedsReconsent(PollTarget target) {
        connections.findById(target.connectionId()).ifPresent(connection -> {
            log.info("room poll token rejected: connectionId={}", connection.id());
            connections.save(connection.needingReconsent());
        });
    }
}
