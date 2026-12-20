# Infra Report: TASK-009, devops, round-02

Роль: devops (повторная проверка сборки на шаге DELIVERY).
Дата: 2026-12-06 (GMT+7).
Цель: восстановить доступ к внутреннему npm-реестру **Nexus** (`nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`),
который на `npm ci` давал `E401`, и подтвердить полную сборку `./mvnw -B verify` (NFR-01/AC-06/AC-08).

## Цель 1 — доступ к Nexus: результат

### Сетевая доступность сервера — ЕСТЬ

| Проверка | Результат |
|---|---|
| TCP 443 до `nexus.dev.ppod.cbr.ru` | **reachable** |
| `https://nexus.dev.ppod.cbr.ru/` | HTTP **200** |
| `https://nexus.dev.ppod.cbr.ru/service/rest/v1/status` (без auth) | HTTP **200** |

Сервер Nexus **жив** и доступен из этой сети. Проблема — **не сеть**, а **аутентификация**.

### Содержимое конфигурации npm (имена/факты, без раскрытия секретов)

- `~/.npmrc` — единственный источник auth-конфигурации; содержит:
  - `registry=https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/`
  - `_auth` (base64 credential) для `.../ppod-npm-trusted/`
  - `_password`, `username` для `.../ppod-npm-trusted/` и `.../ppod-npm-virtual/`
  - `always-auth=true`, `strict-ssl=false`
  - скоупы `@cbrf`, `@cbkit`, `@cbkit-cis`, `@cbkit-zulfiya` → `ppod-npm-virtual`
- `~/.config/npmrc`, `~/.netrc`, `/root/.npmrc`, `process-ui/frontend/.npmrc`, корневой `.npmrc` — **отсутствуют**.
- Переменные окружения `NPM_*`/`NEXUS_*`/`*_TOKEN`/`*_REGISTRY` — **не заданы**.
- `.github/workflows/**` — **отсутствуют**; отдельного CI-токена для реестра нет.
- `frontend-maven-plugin` в `process-ui/pom.xml` — `npm ci` + `npm run build`, реестр берётся из пользовательского `~/.npmrc`.

### Проверка аутентификации — НЕ ПРОХОДИТ (сервер отклоняет локальные креды)

| Запрос | Код |
|---|---|
| `curl -H "Basic <_auth из ~/.npmrc>" .../ppod-npm-trusted/bpmn-js` | **401** |
| `curl -H "Basic <base64(username:password из _password)>" .../ppod-npm-trusted/bpmn-js` | **401** |
| `curl -H "Basic <креды>" /service/rest/v1/repositories` (требует auth) | **401** |
| `curl -H "Basic <креды>" /service/rest/v1/search?repository=ppod-npm-trusted&name=bpmn-js` | **401** |
| анонимно (без заголовка) `.../ppod-npm-trusted/bpmn-js` | **401** |
| анонимно `.../ppod-npm-virtual/bpmn-js` | **401** |
| анонимно `/service/rest/v1/search?repository=ppod-npm-trusted` | 200, но `items: []` |
| анонимно `/service/rest/v1/search?name=bpmn-js` | 200, но `items: []` |

Ключевые выводы:
- `_auth` в `~/.npmrc` **согласован** с `username`/`_password` (base64(`user:pass`) совпадает с `_auth`) — т.е. локально креды записаны корректно.
- НО сервер **отклоняет** эти креды (`401`) на всех защищённых ресурсах: и на `trusted`, и на `virtual`, и на REST API. Это признак того, что **пароль/токен пользователя `69tytaria@region.cbr.ru` на стороне Nexus устарел, ротирован, отозван, либо учётной записи запрещён доступ** к этим репозиториям.
- Анонимный доступ к репозиториям также **401** (сам реестр не публикует содержимое без валидной учётной записи); `search` возвращает пустой список — confirmed-доступа к бандлам bpmn-io у нас **нет**.

### Бандлы bpmn-io — наличие НЕ подтверждено

`package.json` фронтенда требует `bpmn-js` 13.2.2, `bpmn-moddle` 8.1.0, `camunda-bpmn-js` 3.1.0, `diagram-js` 12.8.1.
Fetched из реестра → 401; search → пусто. Наличие бандлов bpmn-io в trusted-репозитории **проверить невозможно** без валидной аутентификации.

### Пробная сборка `npm ci` из локального кэша — НЕ ПОДХОДИТ

`node_modules/` присутствует, но `npm ci` удаляет и переустанавливает по `package-lock.json` (`resolved`-URL → nexus, 199 вхождений).
Попытка `npm ci --offline` (без сети) → `ENOTCACHED`:

```
npm error code ENOTCACHED
npm error request to https://nexus.dev.ppod.cbr.ru/repository/ppod-npm-trusted/bpmn-js-properties-panel failed:
         cache mode is 'only-if-cached' but no cached response is available.
```

Нужные пакеты (включая `bpmn-js-properties-panel`) в локальном npm-кэше **отсутствуют**; офлайн-сборка невозможна.

### Вывод по Цели 1

**Доступ к Nexus восстановить НЕ удалось.** Это **не сетевая проблема** (сервер отвечает 200),
а **проблема действительности аутентификационных данных пользователя** (401 на всех защищённых ресурсах).
Других источников валидного токена (env, CI, keychain, `.netrc`, проектные `.npmrc`) в системе нет.

## Цель 2 — подтверждение полной сборки: БЛОКИРОВАНО

Из-за недоступности реестра `npm ci` (шаг `npm-ci` в `process-ui`) падает с `E401` → `./mvnw -B verify` → **BUILD FAILURE**.
Java-код, unit/интеграционные тесты и сама сборка фронтенда (`npm run build`/`tsc`) в этом падении **не виноваты** —
как и в round-01, падение происходит до Java-модулей, на шаге `npm ci`.

## Окружение (версии) — без изменений

| Компонент | Версия |
|---|---|
| Java (runtime для Maven) | 25.0.3 (LTS), Oracle |
| Maven (обёртка `./mvnw`) | 3.9.16 |
| Node.js (хост, `npm ci` вне Maven) | v18.20.8 / npm 10.8.2 |
| Node.js/npm в `process-ui/target` (frontend-maven-plugin) | v22.11.0 / npm 10.9.0 |
| Docker Engine / Compose | 25.0.5~astra1 / 2.20.2~astra1 |

## Вердикт

**BLOCKED.** Полная сборка `./mvnw -B verify` не подтверждена: требуется восстановить действительные креды к
внутреннему Nexus `ppod-npm-trusted` (+ подтвердить наличие бандлов bpmn-io) со стороны владельца Nexus/токена.
Смена на публичный реестр без указания менеджера **не выполнялась** (запрещено условием).
