# Declaracion de uso de Inteligencia Artificial

Segun las indicaciones de la EFT, se declara que herramientas de IA se usaron y como.

## Herramientas
- **Hermes Agent** (asistente de IA con modelos Claude de Anthropic), usado por Marcelo Perez (Traker19).

## Como se uso (flota-service)
| Area | Uso de la IA | Revision / validacion del equipo |
|---|---|---|
| Dockerfile, `docker-compose.yml`, `docker-stack.yml`, scripts `swarm/` | Propuesta inicial y ajustes (multi-stage, usuario no root, healthcheck, secretos, red overlay) | Los comandos se ejecutaron con asistencia del agente (incluida la creacion de la infraestructura en el Learner Lab); el estudiante revisa y explica cada configuracion y su funcionamiento |
| Pipeline CI/CD (`.github/workflows/ci-cd.yml`, `deploy/`) | Redaccion del workflow y scripts de despliegue en AWS | Ejecuciones reales del pipeline en GitHub Actions, corregidas hasta quedar en verde |
| Cola SQS, Lambda, API Gateway (`lambda-alertas/`) | Codigo base de la Lambda, `serverless.yml` y publicador SQS | Prueba e2e (`pruebas/e2e.sh`) y 6 + 27 pruebas automatizadas |
| Tests y documentacion tecnica (`README`, `docs/`) | Generacion y redaccion de borradores | Borradores revisados por el estudiante |
| Diagrama de arquitectura | Generado con un script (SVG/drawio) a partir de la arquitectura real | Contrastado por el estudiante con la arquitectura desplegada |
| Guion y video | Borrador de guion y grabacion de las escenas de pantalla (terminal, consola AWS, GitHub Actions) con scripts del agente, sobre el codigo y la infraestructura reales | El estudiante narra con su propia voz y explica cada escena |

## Lo que NO se hizo con IA
- Las **reflexiones individuales** (`reflexion-*.md`) las escribe cada estudiante sin apoyo de IA.
- Las conclusiones y justificaciones tecnicas del video las expone el estudiante con su propia voz.

## Pendiente de completar por cada integrante
Cada integrante debe agregar aqui, antes de entregar, el uso de IA en sus propios microservicios (auth, solicitudes, rutas) si corresponde.

Referencia: https://bibliotecas.duoc.cl/ia
