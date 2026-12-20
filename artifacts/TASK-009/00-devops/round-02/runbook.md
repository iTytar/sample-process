# Runbook: TASK-009 (devops, round-02)

Сценарии сборки/запуска/проверки зелёного окружения. Команды — из корня проекта.
Обновлено на раунд-02 (2026-12-06): статус доступа к внутреннему npm-реестру Nexus.

## Полная сборка (фронтенд + backend)

```bash
./mvnw -B verify        # unit + integration (Java) + npm ci + npm run build (фронт)
```

**Актуальный статус:** шаг `npm ci` в `process-ui` падает с `E401` к внутреннему реестру
`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`. Сервер доступен (200 на `/` и `/status`),
но локальные креды пользователя из `~/.npmrc` **отклоняются сервером** (401 и на `trusted`, и на `virtual`,
и на REST API), анонимный доступ к репозиториям тоже 401. Офлайн-кэш неполный (`ENOTCACHED`).
До восстановления действительных кред полная сборка **не проходит**. (см. `infra-report.md`, Q-DEVOPS-02)

## Диагностика доступа к Nexus (без раскрытия секретов)

```bash
# доступность сервера
curl -s -o /dev/null -w '%{http_code}\n' https://nexus.dev.ppod.cbr.ru/ -k --max-time 30
curl -s -o /dev/null -w '%{http_code}\n' https://nexus.dev.ppod.cbr.ru/service/rest/v1/status -k --max-time 30

# проверка аутентификации к реестру (креды — из ~/.npmrc; значения не выводить)
AUTH=$(grep -oP '(?<=//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_auth=")[^"]+' ~/.npmrc)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Basic $AUTH" \
  https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js -k --max-time 20

# npm ping (использует ~/.npmrc)
npm ping --registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/

# содержимое репозитория (поиск бандлов bpmn-io, требует валидной учётки)
curl -s -H "Authorization: Basic $AUTH" \
  'https://nexus.dev.ppod.cbr.ru/service/rest/v1/search?repository=ppod-npm-trusted&name=bpmn-js' -k --max-time 30
```

Ожидаемое при рабочем доступе: `npm ping` → `PONG`, curl → `200` для `bpmn-js`, `search` возвращает бандлы.
Сейчас: `404/401` и пустой `items` — доступ к реестру не подтверждён.

## Сборка backend-модулей (всё равно подтягивает `process-ui`)

```bash
./mvnw -B -pl process-engine,process-gateway,process-model -am verify
```

> `process-gateway` зависит от jar `process-ui`, поэтому любой реакторный прогон включает `process-ui`
> и падает на шаге `npm ci` (E401). Изолировать backend-модули без фронтенд-шага нельзя без изменения сборки.

## Сборка образов (Jib) + поднятие стенда — без изменений (см. round-01 runbook)

```bash
./mvnw -pl process-model  jib:dockerBuild
./mvnw -pl process-engine jib:dockerBuild
./mvnw -pl process-gateway jib:dockerBuild
cp .env.example .env        # при необходимости
docker compose up -d
docker compose ps
```

> Примечание (актуально из round-01): отдельного каталога `docker/` с TLS-стендом EWS в TASK-009 нет —
> стенд только через корневой `docker-compose.yml`. `docker compose config` — валиден.

## Остановка / очистка стенда

```bash
docker compose down          # контейнеры + сеть process-stack (данные в ./.data/, gitignored)
docker compose down -v       # полная очистка данных стенда при необходимости
```

## Проверка зелёного окружения

```bash
docker compose config --quiet && echo OK
docker compose ps
curl -s http://localhost:8080/actuator/health   # gateway
curl -s http://localhost:8082/actuator/health   # engine
curl -s http://localhost:8081/actuator/health   # model
```
