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

# 컨테이너 이미지를 두는 곳.
#
# **Docker Hub가 아니라 여기인 이유는 인증이다.** VM의 서비스 계정이 곧 자격이라 기계에 레지스트리
# 비밀번호를 심을 일이 없다. 저장소를 같은 리전에 두면 당겨 오는 길이 구글 망 안에서 끝나 이그레스도
# 없다. Docker Hub는 토큰을 VM에 두어야 하고, 다른 대륙에서 당겨 오며, 무료 등급의 pull 제한을 받는다.
resource "google_artifact_registry_repository" "images" {
  location      = var.region
  repository_id = "omnime"
  format        = "DOCKER"
  description   = "Omnime container images"

  # 태그가 없는 이미지는 새 이미지에 밀려난 옛 레이어다. 지우지 않으면 저장 용량만 자란다.
  cleanup_policies {
    id     = "drop-untagged"
    action = "DELETE"

    condition {
      tag_state  = "UNTAGGED"
      older_than = "604800s" # 7일. 배포를 되돌릴 창은 남긴다
    }
  }

  # 되돌릴 곳이 없으면 배포 사고가 곧 재빌드다.
  cleanup_policies {
    id     = "keep-recent"
    action = "KEEP"

    most_recent_versions {
      keep_count = 10
    }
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
output "image_repository" { value = google_artifact_registry_repository.images.name }
