# 환경 값의 자리

**한 파일에 섞여 있던 것을 "어디로 가는가"로 나눴다.** 나누는 축이 역할이 아니라 목적지인 이유는,
올릴 때 키를 골라내는 판단이 사라져야 하기 때문이다 — 그 판단이 남아 있으면 언젠가 `DB_URL=localhost`가
운영으로 올라간다.

| 파일 | 복사할 곳 | 운영에서는 |
|---|---|---|
| `app-secrets.env` | `secret/.env.app` | Secret Manager `omnime-app-secrets` |
| `db.env` | `secret/.env.db` | Secret Manager `omnime-db-password` — **값만** 넣는다 (아래) |
| `backup.env` | `secret/.env.backup` | Secret Manager `omnime-backup-r2` |
| `local.env` | `secret/.env.local` | **올라가지 않는다.** 운영은 `app-secrets.env`가 통째로 대신한다 |

```bash
for f in app-secrets db backup local; do cp env-example/$f.env secret/.env.${f%-secrets}; done
```

올릴 때는 파일을 그대로 준다. 고를 것이 없다.

**앱이 읽는 설정은 `app-secrets.env` 하나에 전부 있다.** 저장소에 있던 `deploy/app/prod.env`는
없앴다 — 값을 "비밀인가"로 갈랐더니 `SLACK_ENABLED`는 저장소에 `SLACK_CLIENT_ID`는 시크릿에 있는
꼴이 되어, 제공자 하나를 켜는 데 두 곳을 고쳐야 했다. 여기 없는 것은 배치의 결과(compose의
`environment:`)와 환경마다 다른 인스턴스 무관 값(`application-prod.yml`)뿐이다.

```bash
gcloud secrets versions add omnime-app-secrets  --data-file=secret/.env.app
gcloud secrets versions add omnime-backup-r2    --data-file=secret/.env.backup
gcloud secrets versions add omnime-apns-key     --data-file=secret/AuthKey_*.p8
```

APNs 개인키만 파일이다. 여러 줄 PEM이라 env에 넣으면 줄바꿈에서 깨진다.

**`omnime-db-password`만 파일을 그대로 주지 않는다.** 기동 스크립트가 `POSTGRES_PASSWORD=%s` 줄을
직접 만들어 `/srv/db.env`에 쓰므로, 시크릿에는 **비밀번호 값만** 들어가야 한다. `.env.db`를 통째로
넣으면 `POSTGRES_PASSWORD=POSTGRES_PASSWORD=...`가 되고 **앱이 DB에 못 붙는다** — 그리고 그 증상은
컨테이너가 다 뜬 뒤에야 나타난다.

```bash
grep -m1 '^POSTGRES_PASSWORD=' secret/.env.db | cut -d= -f2- | tr -d '\n' \
  | gcloud secrets versions add omnime-db-password --data-file=-
```

넣고 나서 형식만 확인한다. 값은 화면에 띄우지 않는다.

```bash
gcloud secrets versions access latest --secret=omnime-db-password | grep -q '^POSTGRES_PASSWORD=' \
  && echo '접두어가 붙어 있다' || echo '값만 들어 있다'
```

전체 절차는 `deploy/RUNBOOK.md`에 있다.
