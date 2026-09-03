# state 버킷 자체는 Terraform이 관리할 state를 둘 곳이 없다. 닭과 달걀이라 여기만 로컬 state로
# 한 번 적용하고, 그 뒤로는 아무도 건드리지 않는다.
#
#   terraform -chdir=terraform/bootstrap init
#   terraform -chdir=terraform/bootstrap apply

terraform {
  required_version = ">= 1.9"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.0"
    }
  }
}

provider "google" {
  project = var.project_id
  region  = var.region
}

resource "google_storage_bucket" "state" {
  name     = "${var.project_id}-tfstate"
  location = var.region

  # state를 덮어쓰고 나서야 잘못을 아는 일이 있다. 버전이 없으면 그때 되돌릴 것이 없다.
  versioning {
    enabled = true
  }

  uniform_bucket_level_access = true

  # 이 버킷을 잃으면 인프라 전체를 손으로 되찾아야 한다.
  lifecycle {
    prevent_destroy = true
  }
}

variable "project_id" {
  type = string
}

# state 버킷도 인프라와 같은 리전에 둔다. 다른 리전에 두면 apply마다 대륙을 건너간다.
variable "region" {
  type    = string
  default = "asia-northeast3"
}

output "backend_bucket" {
  value = google_storage_bucket.state.name
}
