package com.jaeychoi.omnime.domain.admin.directory;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PageRequest;
import com.jaeychoi.omnime.support.common.PageResult;

/**
 * 관리 콘솔이 회원을 훑는 조회. <b>{@code domain:user}의 애그리거트를 읽지 않는다</b> — 여기서 필요한
 * 것은 사람마다 여러 표를 가로지른 요약이고, 그것을 도메인 모델 위에서 조립하면 사람 수만큼 조회가
 * 붙는다. 집계는 SQL이 하고 이 포트는 그 결과만 받는다.
 *
 * <p>쓰기가 없다. 콘솔은 회원을 <b>보기만</b> 한다 — 고칠 수 있게 하려면 그때 별도의 유스케이스와
 * 감사 기록이 함께 와야 한다.
 */
public interface AdminUserDirectoryRepository {

    /**
     * {@code query}가 비면 전체를, 있으면 닉네임으로 좁힌다. 이메일로는 찾지 않는다 — 원문을 들고
     * 있지 않은 화면에서 이메일 검색을 열면 <b>검색어 자체가 원문 유출 경로</b>가 된다.
     *
     * <p>{@code status}로 탈퇴 여부를 거른다({@link AdminUserStatusFilter#ALL}이면 거르지 않는다).
     *
     * <p>{@code pageRequest}의 크기는 호출자가 이미 상한을 씌운 값이다. 여기서 다시 자르지 않는다.
     */
    PageResult<AdminUserSummary> findPage(String query, AdminUserStatusFilter status, PageRequest pageRequest);

    Optional<AdminUserDetail> findDetail(UUID userId);
}
