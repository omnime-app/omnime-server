package com.jaeychoi.omnime.domain.integration.room;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionNotFoundException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.connection.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.team.IntegrationTeams;

import lombok.RequiredArgsConstructor;

/**
 * 연동한 계정이 참여 중인 방을 제공자에게 묻고, 그중 사용자가 고른 것을 표시해 돌려준다.
 *
 * <p>목록은 저장하지 않는다. 사용자가 방에 들어가고 나가는 것은 제공자 쪽에서 일어나므로 우리가 들고
 * 있는 사본은 곧 낡는다. 저장하는 것은 선택뿐이다.
 *
 * <p>제공자가 토큰을 거절하면({@link IntegrationAccessTokenRejectedException}) 갱신 실패와 같은 결말이므로
 * 연동을 재동의 상태로 내린다. 그 밖의 실패는 제공자 사정이고, 상태를 건드리지 않은 채 그대로 올린다.
 *
 * <p>방을 고르는 것은 모임장만이다. 경로의 모임과 연동의 모임이 다르면 404다.
 */
@RequiredArgsConstructor
public class ListIntegrationRooms {

    private final IntegrationConnectionRepository connections;
    private final IntegrationRoomRepository rooms;
    private final IntegrationRoomLookup roomLookup;
    private final RefreshIntegrationConnection refresh;
    private final IntegrationTeams teams;

    public List<IntegrationRoomSelection> list(UUID userId, UUID teamId, UUID connectionId) {
        teams.requireOwner(userId, teamId);
        return listFor(connections
                .findLiveByIdAndTeamId(connectionId, teamId)
                .orElseThrow(() -> new IntegrationConnectionNotFoundException(connectionId)));
    }

    /** 모임장 확인을 이미 마친 연동의 방 목록. 선택 저장({@link ReplaceIntegrationRooms})이 이 위에 선다. */
    List<IntegrationRoomSelection> listFor(IntegrationConnection connection) {

        // 만료 직전 토큰으로 물으면 도착할 때쯤 죽어 있다. 갱신은 갱신을 아는 쪽에 맡긴다.
        IntegrationConnection fresh = refresh.ensureFreshAccessToken(connection);

        List<IntegrationRoom> available = lookup(fresh);
        List<IntegrationRoom> selected = refreshedNames(fresh.id(), available);

        Map<String, IntegrationRoom> selectedById = byExternalId(selected);
        return available.stream()
                .map(room -> new IntegrationRoomSelection(
                        room.externalId(), room.name(), selectedById.containsKey(room.externalId())))
                .toList();
    }

    private List<IntegrationRoom> lookup(IntegrationConnection connection) {
        try {
            return roomLookup.lookup(connection);
        } catch (IntegrationAccessTokenRejectedException rejected) {
            throw refresh.reject(connection);
        }
    }

    /**
     * 방 이름은 제공자 쪽에서 바뀐다. 목록을 부르는 김에 저장된 이름도 맞춰 둔다 — 그러지 않으면 앱이
     * 목록 없이 "고른 방"만 그릴 때 옛 이름을 계속 보여준다.
     *
     * <p>제공자 목록에 더 이상 없는 방은 지우지 않는다. 조회 한 번이 사용자의 선택을 지워 버리면
     * 제공자가 일시적으로 일부만 돌려준 날 되돌릴 방법이 없다.
     */
    private List<IntegrationRoom> refreshedNames(UUID connectionId, List<IntegrationRoom> available) {
        List<IntegrationRoom> stored = rooms.findAllByConnectionId(connectionId);
        Map<String, IntegrationRoom> availableById = byExternalId(available);

        List<IntegrationRoom> renamed = new ArrayList<>(stored.size());
        for (IntegrationRoom room : stored) {
            IntegrationRoom current = availableById.get(room.externalId());
            renamed.add(current == null ? room : new IntegrationRoom(room.externalId(), current.name()));
        }
        if (!renamed.equals(stored)) {
            rooms.replaceAll(connectionId, renamed);
        }
        return renamed;
    }

    private static Map<String, IntegrationRoom> byExternalId(List<IntegrationRoom> rooms) {
        Map<String, IntegrationRoom> byId = new LinkedHashMap<>();
        rooms.forEach(room -> byId.put(room.externalId(), room));
        return byId;
    }
}
