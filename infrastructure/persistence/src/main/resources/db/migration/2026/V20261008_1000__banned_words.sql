-- 금칙어(소셜 네트워크 심사 대비, 기획 2026-10-08 Q3). 모임 이름·설명, 닉네임, 모임 일정·일정 조율·공유 일정 제목을 저장할 때 서버가
-- 이 표의 낱말과 견주어 막는다(422 CONTENT_NOT_ALLOWED). 표는 운영 콘솔(/admin/v1/banned-words)이 넣고 뺀다.
--
-- word는 서버가 견주는 모양으로 정리한 값이다 — 글자·숫자만 남기고 소문자(NormalizedText). 사용자의 글도 같은 정리를 거쳐 부분
-- 일치로 본다. 그래서 짧은 낱말은 다른 말 속에서 걸릴 수 있고, 기본 낱말은 그런 일이 적은 것만 고른다("보지"·"씹"·"ass"처럼 평범한
-- 말에 섞이는 것은 넣지 않는다).
--
-- 빼기는 줄을 지우지 않고 disabled_at을 적는다. 다시 넣으면 같은 줄이 살아난다 — 누가 언제 넣었는지가 남는다.
CREATE TABLE banned_words (
    id          UUID         PRIMARY KEY,
    word        VARCHAR(100) NOT NULL,
    category    VARCHAR(16)  NOT NULL CHECK (category IN ('PROFANITY', 'SEXUAL', 'HATE', 'SPAM', 'OTHER')),
    -- 넣은 운영자. 이 마이그레이션이 심은 기본 낱말은 비어 있다. 운영자 계정을 지워도 기록은 남는다(FK 없음).
    created_by  UUID,
    created_at  TIMESTAMPTZ  NOT NULL,
    disabled_at TIMESTAMPTZ,
    CONSTRAINT ck_banned_words_not_empty CHECK (word <> '')
);

-- 같은 낱말은 한 줄. 빠진 낱말을 다시 넣으면 그 줄을 되살린다.
CREATE UNIQUE INDEX uq_banned_words_word ON banned_words (word);

INSERT INTO banned_words (id, word, category, created_at)
SELECT gen_random_uuid(), seed.word, seed.category, now()
  FROM (VALUES
        ('시발', 'PROFANITY'), ('씨발', 'PROFANITY'), ('씨빨', 'PROFANITY'), ('시벌', 'PROFANITY'),
        ('씨벌', 'PROFANITY'), ('ㅅㅂ', 'PROFANITY'), ('ㅆㅂ', 'PROFANITY'), ('개새끼', 'PROFANITY'),
        ('개새기', 'PROFANITY'), ('개색기', 'PROFANITY'), ('개섀끼', 'PROFANITY'), ('병신', 'PROFANITY'),
        ('븅신', 'PROFANITY'), ('좆', 'PROFANITY'), ('존나', 'PROFANITY'), ('씹새', 'PROFANITY'),
        ('씹년', 'PROFANITY'), ('씹할', 'PROFANITY'), ('미친년', 'PROFANITY'), ('미친놈', 'PROFANITY'),
        ('느금마', 'PROFANITY'), ('니애미', 'PROFANITY'), ('니미럴', 'PROFANITY'), ('엠창', 'PROFANITY'),
        ('지랄', 'PROFANITY'), ('fuck', 'PROFANITY'), ('shit', 'PROFANITY'), ('bitch', 'PROFANITY'),
        ('asshole', 'PROFANITY'), ('bastard', 'PROFANITY'), ('cunt', 'PROFANITY'),
        ('섹스', 'SEXUAL'), ('섹파', 'SEXUAL'), ('야동', 'SEXUAL'), ('강간', 'SEXUAL'), ('성매매', 'SEXUAL'),
        ('조건만남', 'SEXUAL'), ('창녀', 'SEXUAL'), ('porn', 'SEXUAL'), ('whore', 'SEXUAL'), ('slut', 'SEXUAL'),
        ('한남충', 'HATE'), ('김치녀', 'HATE'), ('된장녀', 'HATE'), ('틀딱', 'HATE'), ('급식충', 'HATE'),
        ('맘충', 'HATE'), ('쪽바리', 'HATE'), ('짱깨', 'HATE'), ('nigger', 'HATE'), ('nigga', 'HATE'),
        ('faggot', 'HATE'),
        ('바카라', 'SPAM'), ('카지노사이트', 'SPAM'), ('토토사이트', 'SPAM'), ('먹튀검증', 'SPAM')
       ) AS seed (word, category);
