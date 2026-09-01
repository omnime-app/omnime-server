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

variable "region" {
  type    = string
  default = "us-central1"
}
