# 환경 값의 자리

**한 파일에 섞여 있던 것을 "어디로 가는가"로 나눴다.** 나누는 축이 역할이 아니라 목적지인 이유는,
올릴 때 키를 골라내는 판단이 사라져야 하기 때문이다 — 그 판단이 남아 있으면 언젠가 `DB_URL=localhost`가
운영으로 올라간다.

| 파일 | 복사할 곳 | 운영에서는 |
|---|---|---|
| `app-secrets.env` | `secret/.env.app` | Secret Manager `omnime-app-secrets` |
| `db.env` | `secret/.env.db` | Secret Manager `omnime-db-password` |
| `backup.env` | `secret/.env.backup` | Secret Manager `omnime-backup-r2` |
| `local.env` | `secret/.env.local` | **올라가지 않는다.** `deploy/app/prod.env`가 대신한다 |

```bash
for f in app-secrets db backup local; do cp env-example/$f.env secret/.env.${f%-secrets}; done
```

올릴 때는 파일을 그대로 준다. 고를 것이 없다.

```bash
gcloud secrets versions add omnime-app-secrets  --data-file=secret/.env.app
gcloud secrets versions add omnime-db-password  --data-file=secret/.env.db
gcloud secrets versions add omnime-backup-r2    --data-file=secret/.env.backup
gcloud secrets versions add omnime-apns-key     --data-file=secret/AuthKey_*.p8
```

APNs 개인키만 파일이다. 여러 줄 PEM이라 env에 넣으면 줄바꿈에서 깨진다.
