#!/usr/bin/env bash
set -euo pipefail
python=(python3)
if [[ $OSTYPE == msys* ]]; then
  python=(wsl.exe -d Ubuntu -- python3)
  export DOCKER_HOST=npipe:////./pipe/docker_engine
fi
export TF_DATA_DIR="$HOME/.smartcampus-lab/tf-data"
state="$HOME/.smartcampus-lab/tp7.tfstate"
umask 077
mkdir -p "$TF_DATA_DIR" infra/tp7/ansible/inventaire
ssh-keygen -y -P "" -f "${SC_KEY:?missing Jenkins key}" > infra/terraform-tp7/noeud/cle.pub
if [[ $OSTYPE == msys* ]]; then
  export TF_DATA_DIR="$(cygpath -m "$TF_DATA_DIR")"
  state="$(cygpath -m "$state")"
  export MSYS2_ARG_CONV_EXCL='*'
fi
cd infra/terraform-tp7
docker network inspect campusdemo_default >/dev/null || { echo "Start the campusdemo stack on this Docker host first"; exit 1; }
terraform init -input=false -reconfigure -backend-config="path=$state"
terraform validate
terraform plan -input=false -var=campus_network=campusdemo_default -out=tfplan
# Only apply non-destructive lab plans automatically.
terraform show -json tfplan | "${python[@]}" -c 'import sys,json; sys.exit(any("delete" in r["change"]["actions"] for r in json.load(sys.stdin).get("resource_changes",[])))'
terraform apply -input=false tfplan
terraform output -raw inventaire > ../tp7/ansible/inventaire/hosts.ini
