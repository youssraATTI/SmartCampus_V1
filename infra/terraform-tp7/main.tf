terraform {
  backend "local" {}
  required_providers {
    docker = {
      source  = "kreuzwerker/docker"
      version = "~> 4.2.0"
    }
  }
}

provider "docker" {}

variable "campus_network" {
  type    = string
  default = "bridge"
}

locals {
  noeuds = {
    web1 = { ssh = 2221, http = 8081 }
    web2 = { ssh = 2222, http = 8082 }
  }
}

resource "docker_image" "noeud" {
  name = "smartcampus-noeud:1.0"
  build {
    context = "${path.module}/noeud"
  }
  triggers = {
    dockerfile = filesha1("${path.module}/noeud/Dockerfile")
    cle        = filesha1("${path.module}/noeud/cle.pub")
  }
}

resource "docker_container" "web" {
  for_each = local.noeuds
  name     = "campus-lab-${each.key}"
  hostname = each.key
  networks_advanced {
    name = var.campus_network
  }
  image    = docker_image.noeud.image_id

  ports {
    ip       = "127.0.0.1"
    internal = 22
    external = each.value.ssh
  }
  ports {
    ip       = "127.0.0.1"
    internal = 80
    external = each.value.http
  }
}

