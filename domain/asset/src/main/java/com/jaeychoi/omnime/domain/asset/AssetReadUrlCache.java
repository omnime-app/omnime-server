package com.jaeychoi.omnime.domain.asset;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 같은 객체에 대해 이미 내준 읽기 주소를 그대로 다시 내주기 위한 캐시.
 *
 * <p><b>서명 비용을 아끼려는 것이 아니다.</b> presign은 네트워크 호출 없이 로컬에서 계산되므로 매번
 * 새로 만들어도 저렴하다. 문제는 그때마다 <b>주소가 달라진다</b>는 것이다 — 서명 쿼리가 바뀌면
 * 클라이언트의 이미지 캐시에는 처음 보는 URL이라, 같은 사진을 목록에서 볼 때마다 다시 내려받는다.
 * 캐시가 지키는 것은 비용이 아니라 <b>주소의 안정성</b>이다.
 *
 * <p><b>업로드 주소는 캐시하지 않는다.</b> 업로드 presign은 1회용이고 크기·MIME까지 서명에 묶여 있어
 * 재사용하면 안 된다. 이 포트에 읽기 주소만 있는 이유다.
 */
public interface AssetReadUrlCache {

    Optional<PresignedRead> find(String objectKey);

    /**
     * 여러 객체를 한 번에 찾는다. 사람 목록처럼 한 응답에 사진이 여럿 실릴 때 캐시에 줄마다 다녀오지 않게 한다. 없는 키는 결과에서
     * 빠진다. 기본 구현은 하나씩 묻는다 — 한 번에 물을 수 있는 어댑터가 덮어쓴다.
     */
    default Map<String, PresignedRead> findAll(Collection<String> objectKeys) {
        Map<String, PresignedRead> found = new LinkedHashMap<>();
        for (String objectKey : objectKeys) {
            find(objectKey).ifPresent(read -> found.put(objectKey, read));
        }
        return found;
    }

    /**
     * 캐시에 없을 때만 넣고, 최종적으로 캐시에 있는 값을 돌려준다. 같은 객체를 동시에 두 요청이
     * 물어도 둘 다 같은 주소를 받게 하려면 넣는 쪽이 원자적이어야 한다.
     *
     * <p>넣지 않기로 한 경우(남은 수명이 너무 짧은 주소)에는 받은 값을 그대로 돌려준다.
     */
    PresignedRead putIfAbsent(String objectKey, PresignedRead read);
}
