# Infra Report: TASK-009, devops, round-01

Роль: devops (пред-сдача DELIVERY).
Дата: 2026-12-06 (GMT+7).
Цель: подтвердить финальную сборку всего проекта (`./mvnw -B verify`, NFR-01/AC-06/AC-08) и очистить окружение перед сдачей задачи пользователю.

## Что проверено по сборке

### Полная сборка из корня (NFR-01 / AC-06 / AC-08)

Команда: `./mvnw -B verify` (корень проекта).

**Результат: BUILD FAILURE** (Exit code 1).

Reactor Summary:
```
[INFO] process-parent .................................... SUCCESS [ 0.157 s]
[INFO] process-ui ........................................ FAILURE [ 5.328 s]
[INFO] process-gateway ................................... SKIPPED
[INFO] process-model ..................................... SKIPPED
[INFO] process-engine .................................... SKIPPED
[INFO] BUILD FAILURE
```

Точная ошибка (фаза модуля `process-ui`, шаг `npm-ci` из `frontend-maven-plugin`):
```
[ERROR] Failed to execute goal com.github.eirslett:frontend-maven-plugin:1.15.1:npm (npm-ci)
        on project process-ui: Failed to run task: 'npm ci' failed.
        org.apache.commons.exec.ExecuteException: Process exited with an error: 1 (Exit value: 1)
[INFO] npm error code E401
[INFO] npm error Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"
```

### Подтверждение первопричины (не ошибка кода)

Падение вызвано **не compile/test**, а недоступностью npm-реестра для `npm ci`:

- `npm ping` → `E401 Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"`.
- Изолированный `npm ci` (в `process-ui/frontend`) → тот же `E401 NPMCI_EXIT=1`.
- Реестр берётся из `~/.npmrc`: `registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/` (там же `_auth`-токен; Nexus отвечает 401). Локального `.npmrc` в `process-ui/frontend` нет.
- `package-lock.json` содержит `resolved`-URL на `nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/...` → `npm ci` идёт именно в этот реестр и получает 401.

Это **та самая инфраструктурная проблема доступа к внутреннему npm-реестру Nexus, зафиксированная в `00-intake/decisions.md` (DEC-010)** как известное ограничение: «сборка выполнена с публичного registry.npmjs.org, resolved-URL в package-lock нормализованы на Nexus… требуется восстановить auth к внутреннему репозиторию и наличие бандлов bpmn-io там (отдельный шаг devops/инфры)».

Важно: `npm run build` и `npx tsc --noEmit` сами по себе не требуют сети (используют уже установленный `node_modules`) и ранее подтверждены frontend-раундом. Падает именно шаг **`npm ci`** внутри Maven-билда — он всегда обращается к реестру.

### Причина, почему «backend-only» тоже падает

`process-gateway/pom.xml` зависит от `process-ui` (jar), поэтому даже реактор `./mvnw -B -pl process-engine,process-gateway,process-model -am verify` включает `process-ui` и падает на том же шаге `npm ci` (E401). Изолировать backend-модули без фронтенд-шага невозможно без временного изменения сборки (чего devops в рамках пред-сдачи не делает без указания менеджера).

### Вывод по сборке

- `./mvnw -B verify` → **BUILD FAILURE** (не BUILD SUCCESS). NFR-01 / AC-06 / AC-08 **не подтверждены** в этом окружении.
- Критерий «весь проект собирается целиком» (NFR-01/AC-06) **не выполнен** из-за инфраструктурной проблемы аутентификации к внутреннему npm-реестру, а не из-за ошибок Java-кода/тестов/сборки фронтенда.
- Java-модули (`process-model`, `process-engine`, `process-gateway`) по результатам предыдущих раундов собираются и тестируются зелёными (66 unit + 26 *IT, зафиксировано в 03-testing); текущий прогон до них не доходит из-за падения на `process-ui`.

## Окружение (версии)

| Компонент | Версия |
|---|---|
| Java (runtime для Maven) | 25.0.3 (LTS), Oracle (JDK-25.0.3) |
| Maven (обёртка `./mvnw`) | Apache Maven 3.9.16 |
| Node.js (на хосте) | v18.20.8 |
| npm (на хосте) | 10.8.2 |
| Docker Engine | 25.0.5~astra1 |
| Docker Compose | 2.20.2~astra1 |
| Сборка фронтенда | `frontend-maven-plugin` 1.15.1 (node v22.11.0, npm 10.9.0 в `process-ui/target`) |

## Статус инфраструктуры

- Липкий стенд `process-stack` (Kafka + process-model + process-engine + process-gateway) на момент проверки был **остановлен** (все контейнеры `Exited (143)`), сеть `process-stack_process-net` существовала. После очистки **контейнеры удалены, сеть удалена** (см. `changes.md`).
- Запущенные инфраструктурные контейнеры (`jira-mcp`, `ews-mcp`, `mcp-atlassian`, `qdrant`), а также фоновые `java -jar /app/app.jar` (root, порты 8051/8054) — **не относятся к TASK-009** и не изменялись.
- `docker compose config` — валиден (COMPOSE_CONFIG_OK).

## Вердикт по сборке

**BUILD FAILURE** — по инфраструктурной причине (E401 к внутреннему Nexus npm-реестру, DEC-010). Код и Java-сборка не являются причиной падения.
