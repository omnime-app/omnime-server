package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleProposalRepository {

    ScheduleProposal save(ScheduleProposal proposal);

    /**
     * {@code expected} 상태일 때만 {@code next}로 옮기고, 옮겼는지를 돌려준다.
     *
     * <p><b>판정은 애플리케이션이 아니라 DB가 한다.</b> 읽고 나서 쓰면 두 요청이 같은 {@code PENDING}을
     * 읽고 둘 다 "아직 아무도 정하지 않았다"로 판단한다 — 여덟 갈래가 같은 제안을 동시에 수락하면
     * 확정 일정이 여덟 줄 생겼고, 사용자의 달력에는 같은 회의가 여덟 개, 미리 알림도 여덟 벌이 됐다.
     * 조건부 UPDATE는 고친 행 수가 곧 답이라 이길 수 있는 요청이 하나뿐이다.
     *
     * <p>진 요청은 예외를 받아 409가 된다. 조용히 성공으로 두면 클라이언트는 자기가 반영했다고 믿고
     * 실제로 반영한 쪽과 다른 화면을 그린다.
     */
    boolean compareAndSetStatus(UUID id, UUID userId, ProposalStatus expected, ProposalStatus next);

    /**
     * 대기 중인 제안을 <b>고쳐서 수락한 것으로</b> 옮긴다 — {@link ProposalStatus#ACCEPTED}로 옮기고 "고쳐서 넣었다"를 같은 조건부
     * UPDATE 하나로 적는다. {@link #compareAndSetStatus}와 같은 계약이라 대기일 때만 옮기고 옮겼는지를 돌려준다.
     *
     * <p>상태로 가르지 않는 이유는 이미 나가 있는 앱이 모르는 상태를 대기로 읽기 때문이다({@link ProposalStatus}). 이 사실은 앱이
     * 아니라 운영 지표(등록 결과의 "고쳐서 등록")가 읽는다. 수락을 되돌려 대기로 돌아가면 함께 지워진다.
     */
    boolean acceptEdited(UUID id, UUID userId);

    /**
     * 대기 중인 제안을 {@link ProposalStatus#CORRECTED}로 옮기고 고친 제안의 id를 적는다. <b>대기일 때만</b> 옮기므로 옮겼는지를
     * 돌려준다 — {@link #compareAndSetStatus}와 같은 조건부 UPDATE다. 그사이 사용자가 수락했으면 옮기지 않는다.
     */
    boolean markCorrected(UUID id, UUID userId, UUID correctedById);

    /**
     * 대기 중인 제안을 대화의 한 턴이 닫는다 — {@link ProposalStatus#REJECTED}로 옮기고(사용자가 "무시"를 누른 것과 같은 상태) 닫은
     * 요청 id를 <b>같은 조건부 UPDATE 하나로</b> 적는다. 대기일 때만 옮기므로 옮겼는지를 돌려준다 — 그사이 사용자가 수락·무시했으면 그
     * 턴이 닫은 것이 아니다. 소유자를 함께 본다.
     */
    boolean markDismissed(UUID id, UUID userId, UUID requestId);

    /**
     * 요청 여럿이 닫은 카드를 <b>한 번에</b>. 키는 닫은 요청 id이고 값은 만든 차례다. 닫은 것이 없는 요청은 키가 없다. 대화 한 페이지가
     * 턴마다 따로 읽지 않게 한다.
     */
    Map<UUID, List<DismissedProposal>> findDismissedBy(UUID userId, Collection<UUID> requestIds);

    /** 소유자까지 함께 확인한다. 다른 사용자의 제안이면 빈 값이다. */
    Optional<ScheduleProposal> findByIdAndUserId(UUID id, UUID userId);

    /** 해당 상태의 제안을 최신순으로 반환한다. */
    List<ScheduleProposal> findByUserIdAndStatus(UUID userId, ProposalStatus status);

    /**
     * 주어진 제안들과 <b>같은 묶음에 속한 제안 전부</b>. 주어진 제안 자신도 포함한다.
     *
     * <p>기록이 요청 하나가 낳은 제안을 모두 보여주기 위한 것이다. 잡은 결과를 하나만 가리키므로
     * (컬럼이 하나다) 거기서 묶음으로 넓히지 않으면 사진 한 장에서 나온 다섯 건 중 한 건만 보인다.
     *
     * <p>묶음 id가 없는 제안은 자기 자신만 돌아온다 — 한 건짜리 해석에는 묶을 것이 없다.
     */
    List<ScheduleProposal> findGroupMembers(UUID userId, Collection<UUID> ids);

    /**
     * 주어진 제안이 속한 묶음의 크기. 키는 준 id 그대로다.
     *
     * <p>목록이 "일정 몇 건" 한 줄만 보여주는데 제안 본문과 근거 자산까지 읽으면, 사용자가 열어 보지도
     * 않을 것을 페이지마다 통째로 나른다. 세는 데 필요한 것은 개수뿐이다.
     */
    Map<UUID, Long> countGroupMembers(UUID userId, Collection<UUID> ids);

    /**
     * 대상을 <b>다시 찾은</b> 제안을 저장한다. {@link #save}와 다른 점은 대상·후보 링크를 <b>통째로 갈아</b>
     * 끼운다는 것이다.
     *
     * <p>{@link #save}는 링크가 제안이 만들어질 때 정해진다고 보고 없는 것만 더한다. 다시 찾기는 그 전제를
     * 깨는 유일한 경로라 — 어제의 후보가 오늘은 후보가 아닐 수 있다 — 따로 둔다. 기본 구현은 링크를 따로
     * 두지 않는 저장소(시험의 대역)를 위한 것이다.
     */
    default ScheduleProposal saveRetargeted(ScheduleProposal proposal) {
        return save(proposal);
    }

    /**
     * 묶음이 없던 제안을 {@code groupId} 묶음에 넣는다. <b>이미 묶음이 있으면 건드리지 않는다</b> — 조건부 UPDATE라
     * 동시에 온 둘이 서로 다른 묶음을 씌우지 않는다. "전부" 취소의 남은 것을 이어서 불러올 때, 혼자였던 원래 제안과
     * 새 제안을 한 요청의 결과로 묶는 데 쓴다.
     */
    void assignGroup(UUID id, UUID userId, UUID groupId);

    /*
     * ---- 모임 제안 ----
     *
     * 위의 user_id 조회는 전부 개인 제안(team_id IS NULL)만 본다. 모임 제안의 user_id는 연동한 모임장이라, 빠뜨리면 모임장이
     * 개인 경로로 모임 제안을 수락·거절할 수 있다. 모임 제안은 아래 모임 조회로만 닿는다.
     */

    /** 이 모임들의 확인을 기다리는 제안, 새것부터. 끝났거나 삭제 대기인 모임을 거르는 것은 부르는 쪽이다. */
    List<ScheduleProposal> findPendingByTeamIds(Collection<UUID> teamIds);

    /** 이 모임의 제안 하나와 같은 묶음의 제안(잡이 가리키는 첫 제안에서 묶음 전체로). 알림이 쓴다. */
    List<ScheduleProposal> findTeamGroupMembers(UUID teamId, UUID proposalId);

    /**
     * 이 모임의 제안 하나를 <b>잠그고</b> 읽는다({@code SELECT … FOR UPDATE}). 부르는 쪽 트랜잭션 안에서만 쓴다 — 두 멤버가 동시에
     * 처리하면 뒤의 사람이 여기서 기다렸다가 앞사람이 커밋한 상태를 읽는다.
     */
    Optional<ScheduleProposal> lockTeamProposal(UUID id, UUID teamId);

    /** 잠근 모임 제안을 처리한 상태로 적는다. 아직 기다리는 중이었을 때만 바꾸고 바꿨는지를 돌려준다. */
    boolean resolveTeamProposal(UUID id, UUID teamId, ProposalStatus next, UUID resolvedBy);

    /**
     * AI 대화에서 이 모임을 골라 <b>이 사람이 요청한</b> 제안 하나를 잠그고 읽는다({@link ProposalTeam#asked}). 요청한 사람만 처리한다 —
     * 다른 멤버에게는 없는 제안이다. 부르는 쪽 트랜잭션 안에서만 쓴다.
     */
    Optional<ScheduleProposal> lockAskedTeamProposal(UUID id, UUID teamId, UUID userId);

    /** 잠근 요청한 모임 제안을 처리한 상태로 적는다. 아직 기다리는 중이었을 때만 바꾸고 바꿨는지를 돌려준다. */
    boolean resolveAskedTeamProposal(UUID id, UUID teamId, UUID userId, ProposalStatus next);
}
