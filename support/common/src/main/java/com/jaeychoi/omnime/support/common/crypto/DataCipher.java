package com.jaeychoi.omnime.support.common.crypto;

/**
 * 저장소에 평문으로 두면 안 되는 글을 잠그고 푼다.
 *
 * <p><b>열쇠는 DB 밖에 있다.</b> 그것이 이 포트가 있는 이유다 — 디스크 암호화도 TDE도 <b>DB에 들어온</b>
 * 공격자와 <b>밖으로 나간 덤프</b>를 막지 못한다. 잠그는 일을 앱이 하면 DB는 암호문만 들고 있게 된다.
 *
 * <p><b>같은 글도 잠글 때마다 다른 암호문이 된다.</b> IV를 암호문마다 새로 뽑기 때문이다. 그래서
 * 암호문끼리 견주어 같은 글인지 알 수 없고 — 그것이 목적이다 — <b>SQL에서 찾거나 정렬할 수 없다.</b>
 * 찾는 일은 푼 뒤에 서버가 한다.
 *
 * <p>{@code support:common}에 있는 이유는 여러 도메인이 함께 쓰기 때문이고, 구현이 바깥과 아무것도
 * 주고받지 않기 때문이다 — 순수 계산이라 {@code infrastructure}로 갈 까닭이 없다.
 */
public interface DataCipher {

    /** 잠근다. {@code null}은 {@code null}로 지나간다 — 없는 값과 빈 값을 가르는 것은 부르는 쪽 일이다. */
    byte[] seal(String plainText);

    /**
     * 푼다.
     *
     * @throws DataDecryptionException 봉투가 아니거나, 그 판을 모르거나, 열쇠가 없거나, 내용이 손상됐을 때.
     *     <b>네 경우를 가려 던진다</b> — "왜 못 푸는지"가 열쇠 사고와 데이터 사고를 가르는 유일한 단서다
     */
    String open(byte[] sealed);

    /**
     * 이 암호문을 잠근 열쇠 번호. <b>풀지 않고</b> 읽는다.
     *
     * <p>열쇠를 갈 때 "옛 열쇠로 잠긴 것이 몇 건 남았나"를 세는 자리가 이것이다. 세어 보지 않고 옛
     * 열쇠를 지우면 그 순간 못 푸는 행이 생기는데, 그것을 알게 되는 것은 사용자가 일정을 열 때다.
     */
    int keyVersionOf(byte[] sealed);
}
