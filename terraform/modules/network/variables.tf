variable "name" {
  type = string
}

variable "region" {
  type = string
}

# 키가 곧 네트워크 태그가 된다. 태그와 서브넷이 어긋나면 방화벽이 엉뚱한 것을 막는다.
variable "subnets" {
  type = map(string)
}

# dev에 닿을 수 있는 주소. 집·사무실 IP를 넣는다. 비워 두면 아무도 닿지 못한다 —
# 그것이 0.0.0.0/0보다 안전한 기본값이다.
variable "dev_allowed_cidrs" {
  type    = list(string)
  default = []
}
