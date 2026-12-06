# Runbook: TASK-009 (devops, round-08, финальная DELIVERY-приёмка)

Команды для чистой полной сборки с установкой и проверки зелёного окружения. Все шаги — из корня проекта
`/home/region.cbr.ru/69tytaria/projects/github/sample-process`.

## Окружение

- Java 25.0.3 (LTS), Maven Wrapper 3.9.16, Node (Maven) v22.11.0 / npm 10.9.0, Docker 25.0.5~astra1 /
  Compose 2.20.2~astra1.

## Креды Nexus

- Креды — в корневом `.env` (`USER`, `PASSWORD`); реестр — в `~/.npmrc` (registry -> `ppod-npm-trusted`).
- **ВАЖНО**: значение `PASSWORD` содержит метасимвол `&`. **НЕ использовать `set -a; . ./.env`**
  (пароль обрезается -> 401). Безопасное чтение (если нужно передать креды вручную):

  ```bash
  USER=$(awk -F= '/^USER=/{sub(/^[^=]*=/,""); print}' .env)
  PASSWORD=$(awk -F= '/^PASSWORD=/{sub(/^[^=]*=/,""); print}' .env)
  ```
- `~/.npmrc` уже настроен на внутренний реестр `ppod-npm-trusted` (auth, `always-auth=true`,
  `strict-ssl=false`); бэкап `~/.npmrc.bak-2026-12-06` сохранён.

## Шаг 1 — чистая полная сборка с установкой (ответ на вопрос пользователя)

```bash
cd /home/region.cbr.ru/69tytaria/projects/github/sample-process
./mvnw -B clean install
# ОЖИДАНИЕ: BUILD SUCCESS, exit 0. Reactor: process-parent, process-ui (npm ci + npm run build),
# process-gateway, process-model, process-engine — все SUCCESS. Total time ~04:10.
# Итог 220 тестов (138 unit + 82 IT), 0 failures/errors/skipped.
# `install` ставит модули в ~/.m2/repository/net/tyt/process/... (4 jar-а).
# Jib dockerBuild на install пересобирает образы net.tyt.process/*:0.0.1-SNAPSHOT.
```

## Шаг 2 — подтверждение установки в локальный Maven-репозиторий

```bash
find ~/.m2/repository/net/tyt/process -name '*.jar' | sort
# ОЖИДАНИЕ: 4 свежих jar-а (process-engine/gateway/model/ui).
```

## Шаг 3 — подтверждение свежих артефактов и статики UI (фикс включён)

```bash
ls -la process-ui/target/process-ui-0.0.1-SNAPSHOT.jar process-gateway/target/*.jar \
       process-engine/target/*.jar process-model/target/*.jar
ls -la process-ui/target/classes/static/          # index.html + assets/
grep -roE 'bpmndi:BPMNDiagram|isExecutable|historyTimeToLive' process-ui/target/classes/static/assets/
# Маркеры фикса DEC-013 (ensureExecutable/ensureDiagram) в свежем минифицированном бандле.
```

## Шаг 4 — очистка окружения

```bash
docker compose ps                                  # пусто (стенд не поднимался)
docker ps                                          # только MCP-инфраструктура (не TASK-009)
ss -ltnp | grep -E ':(8080|8081|8082|9092)'        # свободны
git check-ignore -v .env process-ui/frontend/node_modules process-ui/frontend/dist \
       process-engine/target .data
rm -f /tmp/opencode/task009*                       # временные логи сборки
```
- Не должны попасть в git: `.env`, `node_modules/`, `dist/`, `target/`, `.data/`.
- `target/` НЕ удалять после чистого билда (нет свежие артефакты); `node_modules`/`~/.npmrc` — рабочие,
  не удалять. Секреты из `.env`/`.npmrc` не выводить/не коммитить.

## Примечания

- Публичный реестр `registry.npmjs.org` НЕ использовать без явного указания менеджера (DEC-010).
- Ручной браузерный сценарий UI/моделлера — зона пользователя при delivery (косвенное подтверждение
  получено инструментально + сборкой; см. test-report round-03).
