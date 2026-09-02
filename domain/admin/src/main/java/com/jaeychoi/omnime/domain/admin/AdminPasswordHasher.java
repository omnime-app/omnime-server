package com.jaeychoi.omnime.domain.admin;

/** 비밀번호 해싱 포트. 알고리즘 선택은 인프라가 갖는다 — 도메인은 "맞는가"만 묻는다. */
public interface AdminPasswordHasher {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String passwordHash);

    /**
     * 계정이 없을 때도 같은 비용을 쓰게 한다. 항상 {@code false}를 돌려준다.
     *
     * <p>없는 이메일이면 해시 비교를 건너뛰게 두면, 응답이 눈에 띄게 빨라져서 <b>응답 시간만으로
     * 어떤 이메일이 등록돼 있는지 가려낼 수 있다.</b> 관리자 계정 목록은 그 자체가 표적이다.
     */
    boolean matchesNoAccount(String rawPassword);
}
