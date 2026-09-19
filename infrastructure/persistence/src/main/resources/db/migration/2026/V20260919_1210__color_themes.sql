-- 앱에서 고르는 컬러 테마. 목록을 서버가 들어 테마를 더하거나 고칠 때 앱을 새로 내지 않는다.
--
-- 앱의 "기본" 테마는 여기 없다 — 시스템 색으로 폰의 밝게/어둡게를 따르는 것이라 서버가 색을 정할 수 없다.
-- 색 칸의 이름과 뜻은 앱의 ThemePalette와 같다. 칸을 더하면 앱도 고쳐야 하므로 목록에 형식 번호를 싣는다.
--
-- **id는 한 번 내보내면 바꾸지 않는다.** 고른 사람의 설정이 이 이름을 가리킨다. 내리고 싶으면 published를 끈다.
CREATE TABLE color_themes (
    id             VARCHAR(32) PRIMARY KEY CHECK (id ~ '^[a-z][a-z0-9-]*$' AND id <> 'standard'),
    name           VARCHAR(32) NOT NULL,
    brightness     VARCHAR(8)  NOT NULL CHECK (brightness IN ('LIGHT', 'DARK')),
    tier           VARCHAR(8)  NOT NULL CHECK (tier IN ('FREE', 'PLUS')),
    sort_order     INT         NOT NULL,
    published      BOOLEAN     NOT NULL DEFAULT TRUE,
    background     CHAR(7) NOT NULL CHECK (background ~ '^#[0-9A-F]{6}$'),
    surface        CHAR(7) NOT NULL CHECK (surface ~ '^#[0-9A-F]{6}$'),
    fill           CHAR(7) NOT NULL CHECK (fill ~ '^#[0-9A-F]{6}$'),
    text_primary   CHAR(7) NOT NULL CHECK (text_primary ~ '^#[0-9A-F]{6}$'),
    text_secondary CHAR(7) NOT NULL CHECK (text_secondary ~ '^#[0-9A-F]{6}$'),
    text_tertiary  CHAR(7) NOT NULL CHECK (text_tertiary ~ '^#[0-9A-F]{6}$'),
    border         CHAR(7) NOT NULL CHECK (border ~ '^#[0-9A-F]{6}$'),
    accent         CHAR(7) NOT NULL CHECK (accent ~ '^#[0-9A-F]{6}$'),
    accent_pressed CHAR(7) NOT NULL CHECK (accent_pressed ~ '^#[0-9A-F]{6}$'),
    on_accent      CHAR(7) NOT NULL CHECK (on_accent ~ '^#[0-9A-F]{6}$'),
    holiday        CHAR(7) NOT NULL CHECK (holiday ~ '^#[0-9A-F]{6}$'),
    saturday       CHAR(7) NOT NULL CHECK (saturday ~ '^#[0-9A-F]{6}$'),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 앱 1.3.x에 들어 있는 15가지와 같은 값. 지금은 모두 무료다.
INSERT INTO color_themes (id, name, brightness, tier, sort_order,
    background, surface, fill, text_primary, text_secondary, text_tertiary, border,
    accent, accent_pressed, on_accent, holiday, saturday)
VALUES
    ('latte', 'LATTE', 'LIGHT', 'FREE', 10, '#FBF7EF', '#FFFDF8', '#EFE7DA', '#3B2F25', '#7D6D5C', '#A79886', '#E6DCCB', '#7A4A2B', '#5E3820', '#FFFFFF', '#C2553D', '#3F6FB0'),
    ('sakura', 'SAKURA', 'LIGHT', 'FREE', 20, '#FDF3F4', '#FFFFFF', '#F7E3E6', '#3D2A2E', '#8C7179', '#B89DA5', '#F0DCE0', '#C44E6B', '#A33D57', '#FFFFFF', '#D64560', '#5B7FD0'),
    ('lavender', 'LAVENDER', 'LIGHT', 'FREE', 30, '#F4F3FB', '#FFFFFF', '#E6E3F5', '#2C2A44', '#716E94', '#A6A3C2', '#E1DEF1', '#6A58C9', '#5444AD', '#FFFFFF', '#D9534F', '#4F7AD8'),
    ('mint', 'MINT', 'LIGHT', 'FREE', 40, '#EEF7F4', '#FFFFFF', '#DCECE6', '#1F3B33', '#5F8177', '#94B2A9', '#D6E9E2', '#23886B', '#1A6C55', '#FFFFFF', '#D6564A', '#3F78C0'),
    ('clay', 'CLAY', 'LIGHT', 'FREE', 50, '#F3ECE6', '#FBF7F3', '#E8DDD3', '#43342B', '#806D60', '#AE9C8F', '#E2D5C9', '#A8572F', '#8A4524', '#FFFFFF', '#B8453A', '#4D72A8'),
    ('paper', 'PAPER', 'LIGHT', 'FREE', 60, '#F7F6F2', '#FFFFFF', '#EBE9E2', '#222222', '#6F6D66', '#A5A39B', '#E5E3DC', '#2B2B2B', '#000000', '#FFFFFF', '#C0392B', '#2F5F9E'),
    ('sky', 'SKY', 'LIGHT', 'FREE', 70, '#F0F6FC', '#FFFFFF', '#DCE9F6', '#1F2E40', '#5E7188', '#93A5BA', '#D9E5F1', '#2F6FB5', '#245A95', '#FFFFFF', '#D2504A', '#2F6FB5'),
    ('butter', 'BUTTER', 'LIGHT', 'FREE', 80, '#FCF8E8', '#FFFEF7', '#F2EBCB', '#3A3320', '#77704F', '#A9A07C', '#ECE3C2', '#9A7A12', '#7C620D', '#FFFFFF', '#C4493B', '#3E6CB0'),
    ('midnight', 'MIDNIGHT', 'DARK', 'FREE', 90, '#0F1936', '#18244A', '#243263', '#E8ECFF', '#A3ADD4', '#6C77A3', '#26345E', '#F5D77A', '#E0BF5A', '#1B1B1B', '#FF8A8A', '#8FB4FF'),
    ('forest', 'FOREST', 'DARK', 'FREE', 100, '#1C3227', '#26402F', '#31513C', '#E6EFE8', '#A6C0AE', '#77957F', '#31503B', '#F1E3B5', '#DCCB95', '#1C3227', '#FF9A8A', '#9FC3FF'),
    ('espresso', 'ESPRESSO', 'DARK', 'FREE', 110, '#2E241D', '#3A2E25', '#4A3B30', '#F1E8DF', '#BBAA98', '#877665', '#4A3C31', '#F3E3C9', '#DDC9A8', '#2E241D', '#FF8C7A', '#9FBDE8'),
    ('dusk', 'DUSK', 'DARK', 'FREE', 120, '#2A2233', '#352B41', '#443853', '#EFE9F5', '#B6A9C8', '#827494', '#453A52', '#F0A3C0', '#DB86A6', '#2A2233', '#FF8E9E', '#A3BDFF'),
    ('slate', 'SLATE', 'DARK', 'FREE', 130, '#1E2530', '#28303D', '#343D4C', '#E9EDF3', '#A9B2C0', '#76808F', '#353E4C', '#9CC3F0', '#7FAADB', '#1E2530', '#FF8F8A', '#9CC3F0'),
    ('wine', 'WINE', 'DARK', 'FREE', 140, '#2C171C', '#3A2027', '#4A2A32', '#F5E9EB', '#C9A9B0', '#93727A', '#4B2B33', '#F2B8A0', '#E09C82', '#2C171C', '#FF9C94', '#A8C4FF'),
    ('black', 'BLACK', 'DARK', 'FREE', 150, '#0B0B0C', '#1A1A1C', '#2A2A2D', '#F2F2F2', '#A3A3A7', '#6A6A6E', '#2A2A2D', '#FFFFFF', '#D9D9D9', '#111111', '#FF6B6B', '#7FA8FF');
