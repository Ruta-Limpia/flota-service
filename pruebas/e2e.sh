#!/usr/bin/env bash
# Prueba de punta a punta contra el API Gateway:
#   cliente -> API Gateway (HTTPS) -> flota-service en Swarm (2 replicas) -> MySQL
#                                           |
#                                           +-> SQS -> Lambda -> SNS (correo)
#
# Uso: bash pruebas/e2e.sh <url-api-gateway-de-flota> [url-de-auth-service]
# flota-service no emite tokens: para el flujo completo hace falta la URL de auth-service
# (su API Gateway o http://<ip>:8081) y que el admin exista (admin@rutalimpia.cl / 123456 por defecto).
# Sin esa URL solo se prueban las rutas publicas y la proteccion (401).
# Si hay credenciales de AWS, tambien revisa en CloudWatch que la Lambda haya enviado la alerta.
# Variables opcionales: E2E_ADMIN_EMAIL, E2E_ADMIN_PASSWORD, LOG_LAMBDA
#   (LOG_LAMBDA por defecto: /aws/lambda/rl-flota-eventos-prod-alertas)
set -euo pipefail

API="${1:?falta la URL del API Gateway de flota-service}"
API="${API%/}"
AUTH="${2:-}"
AUTH="${AUTH%/}"
ADMIN_EMAIL="${E2E_ADMIN_EMAIL:-admin@rutalimpia.cl}"
ADMIN_PASSWORD="${E2E_ADMIN_PASSWORD:-123456}"
LOG_LAMBDA="${LOG_LAMBDA:-/aws/lambda/rl-flota-eventos-prod-alertas}"
inicio_ms=$(( $(date +%s) * 1000 ))
errores=0

ok()    { echo "  OK    $1"; }
falla() { echo "  FALLA $1" >&2; errores=$((errores + 1)); }

# pide algo y deja el codigo en $codigo y el cuerpo en $cuerpo. El primer argumento es la base
# (el codigo HTTP viene en la ultima linea de la salida, asi no hace falta un archivo temporal)
pedir() {
    local base="$1" metodo="$2" ruta="$3" datos="${4:-}" token="${5:-}" salida
    local args=(-s -w '\n%{http_code}' -X "$metodo" --max-time 20)
    [ -n "$datos" ] && args+=(-H 'Content-Type: application/json' -d "$datos")
    [ -n "$token" ] && args+=(-H "Authorization: Bearer $token")
    salida=$(curl "${args[@]}" "$base$ruta" || printf '\n000')
    codigo="${salida##*$'\n'}"
    cuerpo="${salida%$'\n'*}"
}

esperar() { # descripcion codigo-esperado
    if [ "$codigo" = "$2" ]; then ok "$1 ($codigo)"; else falla "$1: se esperaba $2 y llego $codigo ${cuerpo:0:200}"; fi
}

echo "== API Gateway: $API"
if [[ "$API" == https://* ]]; then ok "la entrada publica es HTTPS"; else falla "la URL no es HTTPS"; fi

pedir "$API" GET /actuator/health
esperar "health a traves del API Gateway" 200

pedir "$API" GET "/api/v1/internal/camiones/disponibles?tipoResiduo=PLASTICO"
esperar "la ruta interna no esta publicada en el API Gateway" 404

pedir "$API" GET /api/v1/camiones
esperar "listar camiones sin token" 401

if [ -z "$AUTH" ]; then
    echo "  --    sin URL de auth-service: no se prueba el flujo con token ni la cola"
else
    echo "== Flujo de administrador"
    pedir "$AUTH" POST /api/v1/auth/login "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$ADMIN_PASSWORD\"}"
    esperar "login del admin en auth-service" 200
    token=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' <<< "$cuerpo")

    pedir "$API" GET /api/v1/camiones "" "$token"
    esperar "el admin lista los camiones" 200

    # patente unica: 4 letras mayusculas y 2 numeros
    letras=$(LC_ALL=C tr -dc 'A-Z' < /dev/urandom | head -c 4 || true)
    patente="${letras}$(printf '%02d' $((RANDOM % 100)))"
    pedir "$API" POST /api/v1/camiones "{\"patente\":\"$patente\",\"modelo\":\"Camion E2E\",\"capacidadParadas\":5,\"tiposResiduo\":[\"VIDRIO\"]}" "$token"
    esperar "el admin crea el camion $patente" 201
    camion_id=$(sed -n 's/.*"id":\([0-9]*\).*/\1/p' <<< "$cuerpo")

    pedir "$API" PATCH "/api/v1/camiones/$camion_id/estado" '{"estado":"MANTENCION"}' "$token"
    esperar "el camion pasa a MANTENCION" 200

    echo "== Productor y consumidor (SQS -> Lambda -> SNS)"
    if [ -z "$camion_id" ]; then
        falla "no se obtuvo el id del camion, no se puede revisar la Lambda"
    elif ! command -v aws > /dev/null || ! aws sts get-caller-identity > /dev/null 2>&1; then
        echo "  --    sin credenciales de AWS: no se revisan los logs de la Lambda"
    else
        # el CLI puede devolver varias paginas (un numero por pagina), por eso se suman
        buscar() {
            aws logs filter-log-events --log-group-name "$LOG_LAMBDA" --start-time "$inicio_ms" \
                --filter-pattern "\"$1\"" --query 'length(events)' --output text 2> /dev/null \
                | awk '{ for (i = 1; i <= NF; i++) if ($i ~ /^[0-9]+$/) total += $i } END { print total + 0 }'
        }
        alerta=0
        for _ in $(seq 1 24); do
            alerta=$(buscar "ALERTA enviada camionId=$camion_id patente=$patente ")
            [ "$alerta" -gt 0 ] && break
            sleep 5
        done
        if [ "$alerta" -gt 0 ]; then ok "la Lambda envio la alerta del camion $patente"
        else falla "la Lambda no envio la alerta"; fi
    fi

    # limpieza: el camion de prueba no queda en la base
    pedir "$API" DELETE "/api/v1/camiones/$camion_id" "" "$token"
    esperar "se elimina el camion de prueba" 204
fi

echo
if [ "$errores" -eq 0 ]; then
    echo "Prueba e2e correcta"
else
    echo "Prueba e2e con $errores error(es)" >&2
    exit 1
fi
