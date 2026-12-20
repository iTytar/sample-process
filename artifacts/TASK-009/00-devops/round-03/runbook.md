# Runbook: TASK-009 (devops, round-03)

Сценарии сборки/запуска/проверки зелёного окружения. Команды — из корня проекта.
Обновлено на раунд-03 (2026-12-06): креды из `.env` подставлены и проверены — доступ к Nexus по-прежнему 401.

## Полная сборка (фронтенд + backend)

```bash
./mvnw -B verify        # unit + integration (Java) + npm ci + npm run build (фронт)
```

**Актуальный статус:** шаг `npm ci` в `process-ui` падает с `E401` к реестру
`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`. Сервер доступен (200 на `/service/rest/v1/status`),
но **все** формы кред — живой `_auth` из `~/.npmrc`, снимковый `_auth` и `_authToken` из
`~/.env/2026-11-17 env/.npmrc`, анонимно — дают **401**. Бандлы bpmn-io подтвердить нельзя. До восстановления
действительных кред полная сборка **не проходит**. (см. `infra-report.md`, Q-DEVOPS-02)

## Диагностика доступа к Nexus (без раскрытия секретов)

```bash
# доступность сервера
curl -s -o /dev/null -w '%{http_code}\n' https://nexus.dev.ppod.cbr.ru/service/rest/v1/status -k --max-time 20

# проверка аутентификации к реестру (креды — из ~/.npmrc; значения не выводить)
AUTH=$(grep -oP '(?<=//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_auth=")[^"]+' ~/.npmrc)
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Basic $AUTH" \
  https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js -k --max-time 20

# снимковый _authToken (при наличии)
TOK=$(grep -oP '(?<=//nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/:_authToken=).*' \
  '/home/region.cbr.ru/69tytaria/ОРППОД/.env/2026-11-17 env/.npmrc' | sed 's/^"//;s/"$//')
curl -s -o /dev/null -w '%{http_code}\n' -H "Authorization: Bearer $TOK" \
  https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js -k --max-time 20

# npm ping (использует ~/.npmrc)
npm ping --registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/
```

Ожидаемое при рабочем доступе: `npm ping` → `PONG`, curl → `200` для `bpmn-js`,
`search` возвращает бандлы. Сейчас: `401` и пустой `items` — доступ к реестру не подтверждён.

## Сборка backend-модулей

```bash
./mvnw -B -pl process-engine,process-gateway,process-model -am verify
```

> `process-gateway` зависит от jar `process-ui`, поэтому любой реакторный прогон включает `process-ui`
> и падает на шаге `npm ci` (E401). Изолировать backend без фронтенд-шага нельзя без изменения сборки.

## Сборка образов (Jib) + стенд — без изменений (см. round-01/02)

```bash
./mvnw -pl process-model  jib:dockerBuild
./mvnw -pl process-engine jib:dockerBuild
./mvnw -pl process-gateway jib:dockerBuild
cp .env.example .env        # при необходимости (docker compose читает .env в корне)
docker compose up -d
docker compose config --quiet && echo OK
docker compose ps
```

## Остановка / очистка стенда

```bash
docker compose down
docker compose down -v
```

## Проверка зелёного окружения

```bash
docker compose config --quiet && echo OK
curl -s http://localhost:8080/actuator/health   # gateway
curl -s http://localhost:8082/actuator/health   # engine
curl -s http://localhost:8081/actuator/health   # model
```
