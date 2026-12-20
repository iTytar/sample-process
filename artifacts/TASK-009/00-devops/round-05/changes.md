# Changes: TASK-009 (devops, round-05)

Роль: devops. Что сделано в round-05 по указанию менеджера: использовать вновь созданный пользователем
корневой `.env` (креды Nexus) для доступа к Nexus, затем полная сборка `./mvnw -B verify`.

## Что делали

### Источник кред и сохранность

- Источник кред — корневой `.env` (`/home/region.cbr.ru/69tytaria/projects/github/sample-process/.env`,
  создан пользователем, mtime 2026-12-06 13:08): переменные `USER` и `PASSWORD` (значения не выводились).
  Проектного `process-ui/frontend/.env` — нет.
- `.env` **не изменялся** (только чтение). `~/.npmrc` **не изменялся** (проверка с временным
  `NPM_CONFIG_USERCONFIG` в `/tmp/opencode/`, файл удалён). Бэкап `~/.npmrc` из прошлых раундов сохранён
  (`~/.npmrc.bak-2026-12-06`, вне git).

### Проверка доступа к Nexus

- Сервер жив: `/service/rest/v1/status` → HTTP 200.
- Все запросы с basic `USER`/`PASSWORD` из `.env` дают **401**: `bpmn-js`, `bpmn-moddle`,
  `camunda-bpmn-js`, `diagram-js`, `search` (trusted и virtual), `ppod-npm-virtual` `bpmn-js`.
- Bearer-интерпретация пароля (`_authToken`) → 401. Анонимно на бандлы → 401.
- `npm ping` → `E401 Unable to authenticate, need: BASIC realm="Sonatype Nexus Repository Manager"`.
- Бандлы bpmn-io в trusted-репозитории **не подтверждены**.

### Вывод Цели 1 (доступ)

**Не подтверждён.** Это не сеть (сервер 200), а **недействительные/отозванные креды `USER`/`PASSWORD`
из `.env` на стороне Nexus**: отклоняются и basic, и Bearer, и анонимный доступ.

### Вывод Цели 2 (полная сборка)

`./mvnw -B verify` требует `npm ci` в `process-ui`, обращающийся в Nexus, и детерминированно падает с
`E401` (подтверждено в round-01/02/03 и текущим `npm ping`). Повторный полный прогон не запускался —
результат детерминирован до стадии `npm ci`. NFR-01/AC-06/AC-08 остаются **не подтверждёнными**.

## Что изменено по инфраструктуре/исходникам

**Изменений инфраструктуры, конфигов, исходников и `pom.xml` не вносилось.** `.env` и `~/.npmrc`
не изменялись. Смена реестра на публичный `registry.npmjs.org` — **запрещена** условием без указания
менеджера. Код/`pom.xml` не менялись.

## Очистка окружения (round-05)

- Запускались только диагностические `curl`/`npm`; временные npmrc создавались в `/tmp/opencode/` и удалены.
- Фоновых процессов и контейнеров не поднималось (стенд снят в round-01).
- Артефакты `round-05` записаны в `artifacts/TASK-009/00-devops/round-05/`.

## Затронутые файлы (только артефакты devops, round-05)

- `artifacts/TASK-009/00-devops/round-05/infra-report.md` (новый)
- `artifacts/TASK-009/00-devops/round-05/runbook.md` (новый)
- `artifacts/TASK-009/00-devops/round-05/changes.md` (новый)
- `artifacts/TASK-009/00-devops/round-05/questions-to-manager.md` (новый)
- `artifacts/TASK-009/00-devops/round-05/step.json` (новый)

## Дополнение (пользователь, TASK-009): `.env` в `.gitignore`

- **Запрос пользователя**: не коммитить корневой `.env` с кредами (Nexus `USER`/`PASSWORD`).
- **Изменено**: корневой `.gitignore` — добавлен новый блок в раздел «IDE / ОС» (правило «Секреты/локальные
  креды (TASK-009): не коммитить»):
  ```
  .env
  .env.*
  !.env.example
  ```
  Существующие правила не перезаписывались.
- **Проверка**:
  - `git check-ignore -v .env` → `/.gitignore:18:.env	.env` (правило найдено, `.env` игнорируется).
  - `git check-ignore -v .env.example` → пусто (`.env.example` НЕ игнорируется — `!.env.example` работает).
  - `git status --short .env` → пусто (`.env` больше не в untracked).
- **Безопасность**: содержимое `.env` не читалось и не выводилось; изменён только `.gitignore`.
