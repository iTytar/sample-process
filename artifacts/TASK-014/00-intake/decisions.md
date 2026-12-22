# TASK-014 — Решения (Decisions)

## DEC-001 — Одна задача на три пункта TODO

Три пункта `TODO.md` (jpa-слой, dto→domain, process-common) реализуются в рамках одной задачи TASK-014.
Обоснование: изменения перекрываются в одних и тех же классах/модулях; согласование архитектуры и приёмка проще одним блоком. Источник: ответ пользователя (Q-USER-01).

## DEC-002 — process-common: все общие контракты

В новый модуль `process-common` выносятся не только `EngineOutcome`, а все общие (межмодульные) контракты: в минимум входят `EngineOutcome`, `ApiError`, `CloudEvent`, `TaskEventPayload` и контракты шага/ответа, используемые и `process-model`, и `process-engine`. Точный состав — по `design.md` (архитектор). Источник: ответ пользователя (Q-USER-02).

## DEC-003 — Внешний API не меняется

REST/Kafka API (пути, статусы, форматы JSON) остаются без изменений. Задача — чистый внутренний рефакторинг: пакеты, имена классов, модульная структура. Источник: ответ пользователя (Q-USER-03).

## DEC-004 — Дизайн согласован (APPROVED_BY_USER)

Пользователь согласовал дизайн TASK-014 рев. 1 (`design.md` + ADR-001..004 + `tasks.md` T-01..T-06) без изменений. Артефакт: `01-architecture/approval.md` (итерация 1/3). Источник: ответ пользователя при ARCHITECTURE_APPROVAL (2026-12-22).

## DEC-005 — Q-ARCH-01: вариант A (механическое обновление импортов 3 model-IT разработчиком)

По прямому указанию пользователя (ответ на Q-ARCH-01): разработчику разрешено **механически обновить только импорты** в трёх интеграционных тестах process-model — `TaskCompleteStepApiIT`, `TaskEventConsumerIT`, `ProcessStepStateIT` (пакет `net.tyt.process.model.event` → `net.tyt.process.common.event`) — в рамках T-05. Ассерты, JSON-контракты и логика IT не изменяются. Это единственное исключение из зоны записи разработчика (`*IT.java`); зафиксировано в `tasks.md` T-05 и передаётся разработчику. Источник: ответ пользователя (2026-12-22).

## DEC-006 — Q-ARCH-02: уточнение формулировки design §7 (TaskEntity.fromDomain)

Расхождение D-01 (minor) из `01-architecture/round-01/review.md`: формулировка design §7 «все хранимые поля зеркально» противоречит ADR-003/§7.1 («как текущий fromDto»). Утверждаемая интерпретация: `TaskEntity.fromDomain(Task)` переносит **все хранимые пользовательские поля доменной модели** — 5 полей: `id, name, urgency, assignee, createdAt`; `processKey`/`processInstanceId` (есть в `domain.Task`, но системные поля процесса) **не переносятся** в `fromDomain` (пишутся только синхронной обратной связью `associateProcess` через `setProcessKey/setProcessInstanceId`); `acknoledged` — derived, в сущность не пишется. Поведение идентично прежней `fromDto`, NFR-01 соблюдён. **Код не меняется**; формулировка в `design.md` уточнена в рев. 2 (текстовая правка §7 + история ревизий, основание — DEC-006). Источник: ответ менеджера на Q-ARCH-02 (2026-12-22), review.md round-01 (APPROVED).

## DEC-007 — Задача принята пользователем (ACCEPTED_BY_USER)

Пользователь принял TASK-014 в DELIVERY round 1 без замечаний (2026-12-22). Основание — `04-delivery/round-01/delivery-report.md`: AC 5/5 подтверждены (testing PASS, `./mvnw -B verify` — BUILD SUCCESS, 306 unit + 159 IT, 0 failures), review APPROVED, дефектов нет. Переход: ACCEPTANCE.
