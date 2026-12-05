# Approval: TASK-008 (ARCHITECTURE_APPROVAL, ревизия 2)

- Роль: manager
- Раунд: 04
- Итерация: 2/3 (ревизия 2)
- Вердикт: **APPROVED_BY_USER**
- Дата: 2026-12-05

## Сводка решения

**DEC-010** — замечание пользователя (после запуска статус не меняется; исключить повторный запуск; колонка процесса). Пользователь уточнил: добавить переходное состояние **«НЕ ОПРЕДЕЛЕНО»** (после «Старт» и между событиями шага), хранить `processInstanceId`/`processKey` на задаче, колонка «процесс» (processInstanceId + processKey, при null — `-`).

**ADR-007** — хранение `processInstanceId`/`processKey` на задаче + переходное состояние + защита от повторного запуска (`launchable = state==СОЗДАНА && processInstanceId==null`); новый эндпоинт `POST /api/v1/tasks/{id}/process`; резервная корреляция по `processInstanceId`.

**ADR-008** — debug-логирование приёма/обработки событий в process-model (уровень DEBUG, по умолчанию INFO, `logging.level.<package>`).

**Причина «статус не меняется»:** латентность/асинхронность + хрупкая корреляция по `businessKey` (возможен `null` → пропуск) + нечитаемый технический статус. Закрывается избыточно (синхронное «НЕ ОПРЕДЕЛЕНО» + резервная корреляция по processInstanceId + логирование для диагностики).

**Затрагиваемые файлы:** `process-model/**` (domain Task + processInstanceId/processKey, DTO, TaskService, TaskEventService, TaskEventConsumer, новый endpoint), `process-engine/**` (при необходимости — обратная связь), `process-ui/frontend/**` (колонка «процесс», launchable по processInstanceId). `process-gateway` — без изменений.

**Проверка:** `./mvnw -B verify` (BUILD SUCCESS), `npm run build`; end-to-end AC-04/08/09/10 через embedded Kafka. AC-01..07 не регрессируют.

## Ответ пользователя

Пользователь **согласовал** ревизию 2 (итерация 2/3) без замечаний → `APPROVED_BY_USER`. Переход к DEVELOPMENT.
