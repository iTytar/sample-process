# Переменные окружения — TASK-005, DEV_OPS, round-03

## Имена образов (Jib) и связка с compose
| Переменная | Default | Где используется | Назначение |
|---|---|---|---|
| PROJECT_GROUP | net.tyt.process | compose `image:` | группа/имя реестра (совпадает с project.groupId) |
| PROJECT_VERSION | 0.0.1-SNAPSHOT | compose `image:` | тег образа (совпадает с project.version) |
| KAFKA_IMAGE | apache/kafka:3.9.1 | kafka.image | образ брокера (KRaft, DEC-002) |
| KAFKA_BOOTSTRAP_SERVERS | kafka:29092 | process-engine.env | внутренний адрес брокера (FR-04) |
| GATEWAY_PORT / MODEL_PORT / ENGINE_PORT / KAFKA_EXT_PORT | 8080 / 8081 / 8082 / 9092 | ports | публикуемые порты наружу (FR-03) |

## Maven-свойства родителя (pluginManagement Jib)
| Свойство | Значение | Назначение |
|---|---|---|
| jib-plugin.version | 3.4.0 | версия jib-maven-plugin |
| jib.docker.skip | false | dockerBuild (install) выполняется |
| jib.registry.skip | true | build (deploy) пропускается — registry не используем |

## Итоговые образы сервисов
- `net.tyt.process/process-gateway:0.0.1-SNAPSHOT`
- `net.tyt.process/process-model:0.0.1-SNAPSHOT`
- `net.tyt.process/process-engine:0.0.1-SNAPSHOT`

## Связки портов
- 8080 → process-gateway; 8081 → process-model; 8082 → process-engine; 9092 → kafka EXTERNAL.
- Внутри сети: kafka:29092 (INTERNAL), process-model:8081.

## Правила валидации
- Никаких секретов в коммитимых файлах (NFR-03).
- Каталог данных `.data/` (DEC-001), подкаталог на сервис.
- Jib `to.image = ${project.groupId}/${project.artifactId}:${project.version}` должен совпадать с `image:` в compose.
- `workingDirectory=/app` → дефолтные пути H2 `./data/h2/...` = `/app/data/h2/...` (DEC-004), тома согласованы.
- `mainClass` не задаётся вручную (Jib берёт из Spring Boot-репакета).
