# 버킷 이름은 bootstrap이 출력한 값이다. prefix가 환경마다 달라 state가 섞이지 않는다.
terraform {
  required_version = ">= 1.9"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.0"
    }
  }
  backend "gcs" {
    # bucket = "<project-id>-tfstate"   # terraform init -backend-config= 로 넘긴다
    prefix = "shared"
  }
}

provider "google" {
  project = var.project_id
  region  = var.region
}

variable "project_id" { type = string }

# 서울. 사용자가 한국에 있고 앱이 화면마다 서버를 부르므로, 왕복 지연이 체감에 가장 크게 남는다.
variable "region" {
  type    = string
  default = "asia-northeast3"
}

# 서버를 다른 계정·프로젝트로 옮기는 동안 새 쪽에서만 true(deploy/MIGRATION.md). 끝나면 false로 apply해 닫는다.
variable "migration_tunnel" {
  type    = bool
  default = false
}
