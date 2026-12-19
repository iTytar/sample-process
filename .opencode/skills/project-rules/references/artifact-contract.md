# Контракт артефактов

Артефакты — единственный источник истины о ходе задачи. Всё, чего нет в `artifacts/`, для процесса не существует.

## Расположение

```text
artifacts/
└── TASK-001/
    ├── manifest.json
    ├── history.md
    ├── 00-intake/
    │   ├── requirements.md
    │   ├── questions.md
    │   ├── decisions.md
    │   └── step.json
    ├── 01-architecture/
    │   ├── design.md
    │   ├── adr/
    │   │   └── ADR-001-<имя>.md
    │   ├── tasks.md
    │   ├── approval.md            # шаг ARCHITECTURE_APPROVAL (пишет менеджер)
    │   ├── review.md
    │   ├── questions-to-manager.md
    │   └── step.json
    ├── 02-development/
    │   └── round-01/
    │       ├── plan.md
    │       ├── changes.md
    │       ├── self-check.md
    │       ├── questions-to-manager.md
    │       └── step.json
    ├── 02-frontend/
    │   └── round-01/
    │       ├── plan.md
    │       ├── changes.md
    │       ├── self-check.md
    │       ├── questions-to-manager.md
    │       └── step.json
    ├── 03-testing/
    │   └── round-01/
    │       ├── test-plan.md
    │       ├── test-report.md
    │       ├── defects.md
    │       ├── questions-to-manager.md
    │       └── step.json
    ├── 04-delivery/
    │   └── round-01/
    │       ├── delivery-report.md
    │       └── step.json
    └── 05-acceptance/
        ├── checklist.md
        ├── decision.md
        └── step.json
```

Нумерация `04-delivery`/`05-acceptance` действует для задач, начатых после введения шага DELIVERY (DEC-015); в уже завершённых задачах каталог `04-acceptance` остаётся историческим.

Зона `00-devops/` — проектная (инфраструктура окружения), ведётся отдельно от жизненного цикла задачи: `artifacts/00-devops/` и профильные файлы настройки окружения (`.env.example`, `Dockerfile`, `docker-compose.yml`, `docker/**`, `scripts/**`, `.github/workflows/**`). Внутри — раунды `round-NN/` (инфра-отчёт, конфиг окружения, runbook, изменения).

## Идентификаторы

| Сущность | Формат | Пример |
|---|---|---|
| Задача | `TASK-NNN` | `TASK-001` |
| Функциональное требование | `FR-NN` | `FR-01` |
| Нефункциональное требование | `NFR-NN` | `NFR-01` |
| Критерий приёмки | `AC-NN` | `AC-01` |
| Задача разработки | `T-NN` | `T-01` |
| Архитектурное решение | `ADR-NNN` | `ADR-001` |
| Решение менеджера | `DEC-NNN` | `DEC-001` |
| Вопрос роли | `Q-<РОЛЬ>-NN` | `Q-ARCH-01` |
| Дефект | `DEF-NNN` | `DEF-001` |
| Раунд | `round-NN` | `round-02` |

`TASK-ID` выдаётся менеджером: следующий свободный номер в `artifacts/`. Переиспользовать ID нельзя.

## manifest.json

```json
{
  "task_id": "TASK-001",
  "title": "Краткое название задачи",
  "status": "INTAKE",
  "current_step": "00-intake",
  "round": 1,
  "max_rounds": 3,
  "stack": "java-spring",
  "auto_commit": true,
  "created_at": "2026-11-14T10:00:00Z",
  "updated_at": "2026-11-14T10:20:00Z",
  "gates": {
    "intake": "passed",
    "architecture": "pending",
    "architecture_approval": "pending",
    "development": "pending",
    "review": "pending",
    "testing": "pending",
    "delivery": "pending",
    "acceptance": "pending"
  },
  "cycles": []
}
```

Допустимые значения гейта: `pending`, `passed`, `failed`, `not_applicable`.

При переходе на новый раунд в `cycles` добавляется запись:

```json
{
  "round": 2,
  "reason": "FAIL",
  "source": "03-testing/round-01/test-report.md",
  "opened_defects": ["DEF-001"],
  "started_at": "2026-11-14T12:00:00Z"
}
```

## step.json

Пишется после каждого шага каждой роли, включая менеджера.

```json
{
  "task_id": "TASK-001",
  "step": "02-development",
  "round": 1,
  "role": "developer",
  "status": "DONE",
  "verdict": "READY_FOR_REVIEW",
  "inputs": [
    "01-architecture/design.md",
    "01-architecture/tasks.md",
    "00-intake/decisions.md"
  ],
  "outputs": [
    "02-development/round-01/changes.md",
    "02-development/round-01/self-check.md"
  ],
  "open_questions": 0,
  "started_at": "2026-11-14T11:00:00Z",
  "finished_at": "2026-11-14T11:40:00Z"
}
```

Допустимые `status`: `IN_PROGRESS`, `DONE`, `BLOCKED`, `FAILED`.

Вердикты по шагам:

| Шаг | Роль | Вердикты |
|---|---|---|
| `00-intake` | manager | `READY_FOR_ARCHITECTURE`, `BLOCKED` |
| `00-devops` | devops | `READY`, `BLOCKED` |
| `01-architecture` | architect | `READY_FOR_DEVELOPMENT`, `REWORK`, `BLOCKED` |
| `architecture_approval` | manager | `APPROVED_BY_USER`, `DESIGN_REVISION`, `BLOCKED` |
| `02-development` | developer | `READY_FOR_REVIEW`, `BLOCKED` |
| `02-frontend` | frontend | `READY_FOR_REVIEW`, `BLOCKED` |
| `architecture_review` | architect | `APPROVED`, `REWORK`, `BLOCKED` |
| `03-testing` | tester | `PASS`, `FAIL`, `BLOCKED` |
| `04-delivery` | manager | `ACCEPTED_BY_USER`, `DELIVERY_REWORK`, `BLOCKED` |
| `05-acceptance` | manager | `ACCEPTED`, `REWORK`, `BLOCKED` |

## history.md

Только дописывание, старые записи не редактируются.

```md
## 2026-11-14T10:20:00Z — 01-architecture
- Роль: architect
- Статус: DONE, вердикт: READY_FOR_DEVELOPMENT
- Файлы: design.md, adr/ADR-001-*.md, tasks.md
- Вопросы: Q-ARCH-01 → DEC-002
- Комментарий: выбрана PostgreSQL из-за требований к транзакциям.
```

## Неизменяемость

- `00-intake/**`, `01-architecture/**`, `05-acceptance/**` — перезаписываются только при явном пересмотре шага; причина фиксируется в `history.md` и новом `DEC-...`.
- `02-development/round-NN/**`, `02-frontend/round-NN/**` и `03-testing/round-NN/**` — **неизменяемы** после завершения раунда. Исправления — только в новом раунде.
- Если нужно поправить опечатку в старом раунде, это делается отдельным коммитом с пометкой в `history.md`.

## Git-политика

Артефакты версионируются полностью (полный аудит).

- `.gitignore` исключает только сборочный мусор (`target/`, `*.log`), но не `artifacts/`.
- После каждого завершённого шага менеджер делает коммит:

```text
TASK-001: 02-development round-01
```

- Коммит содержит артефакты шага и изменения кода, если они относятся к этому шагу.
- Если репозитория нет или пользователь отключил авто-коммиты (`auto_commit: false`), менеджер не коммитит, но фиксирует это в `history.md`.
- `git push` запрещён всем ролям.

## Матрица доступа к артефактам

| Каталог | manager | architect | developer | frontend | tester | devops |
|---|---|---|---|---|---|---|
| `00-intake/**` | запись | чтение | чтение | чтение | чтение | чтение |
| `00-devops/**` | чтение | чтение | чтение | чтение | чтение | запись |
| `01-architecture/**` | чтение¹ | запись | чтение | чтение | чтение | чтение |
| `02-development/**` | чтение | чтение | запись | чтение | чтение | чтение |
| `02-frontend/**` | чтение | чтение | чтение | запись | чтение | чтение |
| `03-testing/**` | чтение | чтение | чтение | чтение | запись | чтение |
| `04-delivery/**` | запись | чтение | чтение | чтение | чтение | чтение |
| `05-acceptance/**`, `manifest.json`, `history.md` | запись | чтение | чтение | чтение | чтение | чтение |

Попытка писать в чужой каталог блокируется permissions. Если роли нужен файл вне её зоны — она просит менеджера расширить задачу или делает вопрос.

¹ Исключение: `01-architecture/approval.md` записывает менеджер на шаге `ARCHITECTURE_APPROVAL` (остальное в каталоге — зона архитектора).
