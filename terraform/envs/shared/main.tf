# VPC·방화벽·이미지 저장소. dev와 prod가 함께 쓰므로 state를 따로 둔다 — 한쪽을 apply하다 네트워크를
# 건드리는 일이 없어야 한다.

module "network" {
  source = "../../modules/network"

  name    = "omnime"
  region  = var.region
  subnets = { prod = "10.0.1.0/24", dev = "10.0.2.0/24" }

  # 역할에서 역할로 나는 길. **여기 없는 조합은 닿지 않는다.**
  role_paths = {
    "nginx-to-app" = { from = "nginx", to = "app", port = 8080 }
    "app-to-db"    = { from = "app", to = "db", port = 5432 }
    "app-to-redis" = { from = "app", to = "redis", port = 6379 }
  }

  dev_allowed_cidrs = var.dev_allowed_cidrs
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

# TODO: 비밀값은 Secret Manager에 두고 여기서 껍데기만 만든다. 값은 gcloud로 넣는다 —
#       tfvars에 넣으면 state에 평문으로 남는다.
#       google_secret_manager_secret { OPENROUTER_API_KEY, DB_PASSWORD, ... }

variable "dev_allowed_cidrs" {
  type    = list(string)
  default = []
}

output "network_name" { value = module.network.network_name }
output "subnet_ids" { value = module.network.subnet_ids }
output "dockerhub_token_secret" { value = google_secret_manager_secret.dockerhub_token.secret_id }
