#!/usr/bin/env bash
# Cambia la cantidad de replicas de flota-service y muestra donde quedaron.
# Uso: bash swarm/escalar.sh <replicas>
set -euo pipefail

N="${1:?indica la cantidad de replicas, por ejemplo: bash swarm/escalar.sh 4}"

docker service scale "flota_flota-service=$N"
docker service ps flota_flota-service --filter desired-state=running \
    --format 'table {{.Name}}\t{{.Node}}\t{{.CurrentState}}'
