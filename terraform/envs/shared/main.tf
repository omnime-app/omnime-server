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

# TODO: 비밀값은 Secret Manager에 두고 여기서 껍데기만 만든다. 값은 gcloud로 넣는다 —
#       tfvars에 넣으면 state에 평문으로 남는다.
#       google_secret_manager_secret { OPENROUTER_API_KEY, DB_PASSWORD, ... }

variable "dev_allowed_cidrs" {
  type    = list(string)
  default = []
}

output "network_name" { value = module.network.network_name }
output "subnet_ids" { value = module.network.subnet_ids }
