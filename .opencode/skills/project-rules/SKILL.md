---
name: Регламент ролевой разработки
description: Общий регламент командной разработки с ролями менеджер, архитектор, разработчик, тестировщик. Артефакты после каждого шага, гейты качества, циклы доработки и протокол вопросов через менеджера.
---

# Регламент ролевой разработки

Навык задаёт процесс, общий для всех пяти ролей. Стековые правила вынесены в `references/stacks/`; для Java/Maven/Spring читай `references/stacks/java-spring.md`.

## Роли

| Роль | Режим | Ответственность | Общается с пользователем |
|---|---|---|---|
| `manager` | primary | intake, оркестрация, вопросы, согласование архитектуры, сдача задачи, приёмка, артефакты | **да, единственный** |
| `architect` | subagent | дизайн, ADR, декомпозиция, пересмотр дизайна, review реализации | нет |
| `developer` | subagent | код, unit-тесты, сборка | нет |
| `tester` | subagent | интеграционные тесты, дефекты, вердикт | нет |
| `devops` | subagent | окружение и инфраструктура: переменные, Docker-стенд, TLS, CI/CD | нет |

Жёсткое правило: **только менеджер задаёт вопросы пользователю**. У остальных ролей инструмент `question` запрещён на уровне permissions. Свой вопрос они оформляют в `questions-to-manager.md` и возвращают в отчёте.

## Конечный автомат

```text
NEW → INTAKE → [DEV_OPS] → ARCHITECTURE → ARCHITECTURE_APPROVAL → DEVELOPMENT → ARCHITECTURE_REVIEW
                                         │            │                 ↑                    │
                                         │            │ правки (≤3)     │ REWORK / FAIL       │
                                         │            ↓                 │                    ↓
                                         └─ DESIGN_REVISION ←───────────┘                TESTING
                                          (пересмотр,                                             │
                                           возврат в APPROVAL)                            FAIL → DEVELOPMENT (новый раунд)
                                                                                                    │
                                                                                                  PASS
                                                                                                    ↓
                                                                                                DELIVERY
                                                                                                 (сдача пользователю)
                                                                                                    │
                                                                                       замечания (≤3 итерации) → полный цикл:
                                                                                       DEVELOPMENT → REVIEW → TESTING → DELIVERY (повтор)
                                                                                                    │
                                                                                       принята (ACCEPTED_BY_USER)
                                                                                                    ↓
                                                                                               ACCEPTANCE → DONE
```

Статусы: `NEW`, `INTAKE`, `DEV_OPS` (опционально), `ARCHITECTURE`, `ARCHITECTURE_APPROVAL`, `DEVELOPMENT`, `ARCHITECTURE_REVIEW`, `TESTING`, `DELIVERY`, `ACCEPTANCE`, `DONE`, `BLOCKED`.

### DevOps (опционально)

`DEV_OPS` — шаг по усмотрению менеджера, не обязательный гейт. Запускай `devops`, если задача требует окружения/инфраструктуры (Docker-стенд, TLS-хранилища, CI/CD, переменные окружения, конфиг запуска). Результат фиксируется в `00-devops/round-NN/` с вердиктом `READY`/`BLOCKED`. Если окружение не требуется — шаг пропускается, статус задачи не меняется.

### Согласование архитектуры (ARCHITECTURE_APPROVAL)

Выполняет менеджер после пройденного Architecture gate и перед DEVELOPMENT.

1. Менеджер готовит **краткую сводку** по `design.md` и ADR: цель решения, ключевые ADR (что и почему), модель данных, API-контракт, риски, альтернативы.
2. Задаёт пользователю вопрос одним пакетом: согласовать дизайн или запросить изменения.
3. Исходы:
   - **Согласовано** — `DEC-NNN` в `00-intake/decisions.md`, артефакт `01-architecture/approval.md` (сводка, ответ пользователя, итерация, вердикт `APPROVED_BY_USER`), `step.json` с вердиктом `APPROVED_BY_USER` → DEVELOPMENT.
   - **Запрошены изменения** — `DEC-NNN` с перечнем правок; архитектор выполняет **ревизию** `design.md`/ADR (новая ревизия, основание DEC); повторное согласование. Лимит — **3 итерации** правок; при исчерпании — статус `BLOCKED` и один сводный вопрос пользователю (варианты + рекомендация).

Гейт — `references/gate-criteria.md` (раздел «Architecture approval gate»).

### Сдача задачи (DELIVERY)

Выполняет менеджер после Testing (вердикт `PASS`) и перед ACCEPTANCE.

1. Менеджер готовит **отчёт о сдаче** `04-delivery/round-NN/delivery-report.md`: что реализовано, как запустить/использовать, подтверждение критериев приёмки (тесты, сборка, артефакты), известные ограничения.
2. Сдаёт задачу пользователю одним вопросом: **принять** или **замечания**.
3. Исходы:
   - **Принята** — `DEC-NNN`, вердикт `ACCEPTED_BY_USER` в `delivery-report.md`, `step.json` → ACCEPTANCE.
   - **Замечания** — `DEC-NNN` с перечнем; **полный цикл доработок**: DEVELOPMENT (новый раунд `round-NN+1`, причина `DELIVERY_REWORK`) → ARCHITECTURE_REVIEW → TESTING → DELIVERY (повтор). Лимит — **3 итерации**; при исчерпании — статус `BLOCKED` и один сводный вопрос пользователю (варианты + рекомендация).

Гейт — `references/gate-criteria.md` (раздел «Delivery gate»).

## Артефакты

Корень — `artifacts/<TASK-ID>/`. После каждого шага обязательно:

1. записать профильные файлы шага;
2. записать `step.json`;
3. обновить `manifest.json`;
4. дописать `history.md`;
5. сделать git-коммит, если авто-коммиты включены.

Прошлые раунды не перезаписываются. Полный контракт — `references/artifact-contract.md`.

## Протокол вопросов

```text
пользователь ⇄ manager
manager → architect / developer / tester / devops
architect / developer / tester / devops → manager: отчёт + questions-to-manager.md
```

1. Суб-агент фиксирует вопрос с ID `Q-<РОЛЬ>-NN`: контекст, почему блокирует, варианты, рекомендация.
2. Менеджер ищет ответ в `requirements.md` и `decisions.md`.
3. Если ответа нет — менеджер спрашивает пользователя и записывает `DEC-NNN`.
4. Ответ передаётся роли со ссылкой на решение.
5. Повторный вопрос с тем же ID запрещён.

## Гейты и циклы

Гейты описаны в `references/gate-criteria.md`. Кратко:

- **Intake**: критерии приёмки измеримы.
- **Architecture**: дизайн покрывает требования, есть ADR и декомпозиция.
- **Architecture approval**: пользователь согласовал дизайн (`APPROVED_BY_USER` в `approval.md` + `DEC-...`); лимит 3 итерации правок.
- **Development**: сборка зелёная, unit-тесты есть, `changes.md` заполнен.
- **Review**: реализация соответствует дизайну.
- **Testing**: все `AC-...` подтверждены, нет открытых `blocker`/`major`.
- **Delivery**: задача сдана пользователю (`ACCEPTED_BY_USER` в `delivery-report.md`); замечания → полный цикл доработок, лимит 3 итерации.
- **Acceptance**: чек-лист закрыт, вердикты `APPROVED`, `PASS`, `ACCEPTED_BY_USER`.

Цикл: `FAIL`/`REWORK` → новый раунд разработки → повторная проверка. Лимит — `max_rounds` (по умолчанию 3). При исчерпании — `BLOCKED` и один сводный вопрос пользователю от менеджера.

## Шаблоны

Отчёты ролей, вопросы, дефекты и финальный отчёт — в `references/report-templates.md`.

## Определение готовности

Задача `DONE`, когда одновременно:

- все критерии `AC-...` закрыты и подтверждены тестами;
- `01-architecture/approval.md` — `APPROVED_BY_USER`;
- `01-architecture/review.md` — `APPROVED`;
- `03-testing/round-NN/test-report.md` — `PASS`;
- нет открытых дефектов `blocker` и `major`;
- задача сдана пользователем: `04-delivery/round-NN/delivery-report.md` — `ACCEPTED_BY_USER`;
- `05-acceptance/decision.md` — `ACCEPTED`;
- артефакты всех шагов сохранены и закоммичены (если git включён).

`DEV_OPS` не входит в обязательную готовность: артефакты `00-devops/` учитываются только если шаг был выполнен.
