# Runbook: TASK-009 (devops, round-07, финал DELIVERY)

Команды для локального запуска/проверки зелёного окружения. Все шаги — из корня проекта
`/home/region.cbr.ru/69tytaria/projects/github/sample-process`.

## Окружение

- Java 25.0.3 (LTS), Maven Wrapper 3.9.16, Node (Maven) v22.11.0 / npm 10.9.0, Docker 25.0.5~astra1 / Compose 2.20.2~astra1.

## Креды Nexus

- Креды — в корневом `.env` (`USER`, `PASSWORD`); реестр — в `~/.npmrc` (registry -> `ppod-npm-trusted`).
- **ВАЖНО**: значение `PASSWORD` содержит метасимвол `&`. **НЕ использовать `set -a; . ./.env`**
  (пароль обрезается -> 401). Безопасное чтение:

  ```bash
  USER=$(awk -F= '/^USER=/{sub(/^[^=]*=/,""); print}' .env)
  PASSWORD=$(awk -F= '/^PASSWORD=/{sub(/^[^=]*=/,""); print}' .env)
  ```
- `~/.npmrc` уже настроен на внутренний реестр `ppod-npm-trusted` (auth, `always-auth=true`,
  `strict-ssl=false`); бэкап `~/.npmrc.bak-2026-12-06` сохранён.

## Шаг 1 — полная сквозная сборка (главный критерий AC-06/NFR-01/AC-08)

```bash
cd /home/region.cbr.ru/69tytaria/projects/github/sample-process
./mvnw -B verify
# ОЖИДАНИЕ: BUILD SUCCESS. Reactor: process-parent, process-ui (npm ci + npm run build),
# process-gateway, process-model, process-engine — все SUCCESS. Итого 220 тестов (138 unit + 82 IT),
# 0 failures/errors.
```

## Шаг 2 — смоук стенда (Docker Compose, округ-стойка)

Образы сервисов уже в Docker (собраны через Jib). При необходимости пересобрать:
```bash
./mvnw -B -pl process-model,process-engine,process-gateway jib:dockerBuild
```

Поднять и проверить:
```bash
docker compose up -d                      # kafka -> model/engine -> gateway (healthchecks)
docker compose ps                         # ждём все healthy
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/            # 200 (UI)
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/actuator/health  # 200
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/api/v1/processes # 200 (engine)
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/api/v1/tasks      # 200 (model)
```

Снять:
```bash
docker compose down
```

Примечания смоука:
- `GET /api/v1/processes` **только** на process-engine (или через gateway) — на process-model его нет (там tasks).
- `POST /api/v1/processes` принимает НЕ `application/json` (движок вернёт 415/500) — корректный контракт
  создания подтверждается `*IT` (ProcessStartApiIT / ProcessBpmnAndDeleteApiIT).
- Полноценный ручной сценарий UI/моделлера — на усмотрение пользователя при delivery.

## Шаг 3 — очистка окружения

```bash
docker compose down                        # контейнеры + сеть process-stack_process-net
docker compose ps                          # пусто
ss -ltnp | grep -E ':(8080|8081|8082|9092)'   # свободны
git check-ignore -v .env process-ui/frontend/node_modules process-ui/frontend/dist process-engine/target .data
```
- Не должны попасть в git: `.env`, `node_modules/`, `dist/`, `target/`, `.data/`.
- Временные файлы (сборка/логи) удалить; секреты из `.env`/`.npmrc` не выводить/не коммитить.

## Примечания

- Публичный реестр `registry.npmjs.org` НЕ использовать без явного указания менеджера (DEC-010).
