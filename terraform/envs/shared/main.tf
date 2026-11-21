# VPC·방화벽·이미지 저장소. dev와 prod가 함께 쓰므로 state를 따로 둔다 — 한쪽을 apply하다 네트워크를
# 건드리는 일이 없어야 한다.

module "network" {
  source = "../../modules/network"

  name   = "omnime"
  region = var.region
  # dev는 아직 두지 않는다. 10.0.2.0/24는 그때를 위해 비워 둔 자리다.
  subnets = { prod = "10.0.1.0/24" }

  # 역할에서 역할로 나는 길. **여기 없는 조합은 닿지 않는다.**
  role_paths = {
    "nginx-to-app" = { from = "nginx", to = "app", port = 8080 }
    "app-to-db"    = { from = "app", to = "db", port = 5432 }
    "app-to-redis" = { from = "app", to = "redis", port = 6379 }
  }

  migration_tunnel = var.migration_tunnel

}

# Docker Hub의 private 저장소에서 이미지를 당겨 오기 위한 자격.
#
# **값은 여기 없다.** Terraform은 빈 그릇만 만들고 실제 토큰은 손으로 넣는다 — tfvars에 넣으면 state에
# 평문으로 남고, state 버킷을 읽을 수 있는 사람 전부가 그 토큰을 읽는다.
#
#   printf '%s' '<dockerhub access token>' | gcloud secrets versions add dockerhub-token --data-file=-
#
# 계정 비밀번호가 아니라 **access token**을 넣는다. 토큰은 저장소 읽기로 범위를 좁힐 수 있고 따로
# 폐기할 수 있다. 비밀번호를 넣으면 이 기계가 뚫렸을 때 잃는 것이 저장소 하나가 아니다.
resource "google_secret_manager_secret" "dockerhub_token" {
  secret_id = "dockerhub-token"

  replication {
    auto {}
  }
}

# 앱이 쓰는 비밀값. **하나로 묶은 이유는 키 목록의 원본이 `.env.example`이기 때문이다** — 키마다
# 시크릿을 만들면 목록이 두 곳이 되고, 새 키를 추가한 날 한쪽만 바뀐다.
#
# 대신 **성격이 다른 셋은 나눈다.** 나누는 축은 "누가 읽어야 하는가"다.
resource "google_secret_manager_secret" "app_secrets" {
  secret_id = "omnime-app-secrets"

  replication {
    auto {}
  }
}

# APNs 개인키는 여러 줄 PEM이라 env 파일에 넣으면 줄바꿈에서 깨진다. 파일로 내려두고 앱에는 경로를 준다.
resource "google_secret_manager_secret" "apns_key" {
  secret_id = "omnime-apns-key"

  replication {
    auto {}
  }
}

# 백업을 올릴 R2 자격. **쓰기 전용으로 좁힌 토큰을 넣는다** — 읽기까지 되는 토큰을 db VM에 두면
# 그 기계가 뚫렸을 때 과거의 모든 백업까지 함께 잃는다. 되돌릴 때는 사람이 자기 자격으로 받는다.
resource "google_secret_manager_secret" "backup_credentials" {
  secret_id = "omnime-backup-r2"

  replication {
    auto {}
  }
}

# **DB 비밀번호만 따로 두는 이유는 blast radius다.** 사용자 데이터를 통째로 든 기계가 AI 키와 JWT
# 서명키까지 읽을 이유가 없다. 같은 값이 app 묶음에도 들어가는 대가를 치르지만, 그것은 의도적으로
# 바꿀 때만 만지는 값이다.
resource "google_secret_manager_secret" "db_password" {
  secret_id = "omnime-db-password"

  replication {
    auto {}
  }
}

output "network_name" { value = module.network.network_name }
output "subnet_ids" { value = module.network.subnet_ids }
output "dockerhub_token_secret" { value = google_secret_manager_secret.dockerhub_token.secret_id }

# 값은 여기 없다. 만들어진 그릇에 손으로 넣는다.
#
#   gcloud secrets versions add omnime-app-secrets --data-file=secret/app-secrets.env
#   gcloud secrets versions add omnime-apns-key    --data-file=secret/AuthKey_*.p8
#   printf '%s' '<db password>' | gcloud secrets versions add omnime-db-password --data-file=-
output "app_secret_ids" {
  value = [
    google_secret_manager_secret.app_secrets.secret_id,
    google_secret_manager_secret.apns_key.secret_id,
    google_secret_manager_secret.db_password.secret_id,
    google_secret_manager_secret.backup_credentials.secret_id,
  ]
}
