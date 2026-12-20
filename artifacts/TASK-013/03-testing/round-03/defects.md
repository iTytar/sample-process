# Дефекты: TASK-013, TESTING round-03 (DELIVERY_REWORK, DEC-011)

## DEF-001

- Severity: **minor**
- Критерий: AC-06 / R16 (детерминизм нормализованных байтов при редеплое); ADR-008 п.4 (байтовая идемпотентность)
- Ожидаемо: повторный REST-деплой **идентичного** XML модели → та же версия определения
  (duplicate filtering: нормализованные байты детерминированы, R16/ADR-007)
- Фактически: для модели, содержащей `<documentation>` **без явного `id`** внутри task-узла
  (который конвертируется в `userTask`, т.е. модель **пересериализуется**), повторный деплой
  создаёт **новую версию** определения. Причина: при сериализации moddle выдаёт элементу
  `documentation` без id **случайный UUID** (`id="documentation_<uuid>"`) → байты двух
  «одинаковых» деплоев различаются → duplicate filtering не срабатывает
- Шаги воспроизведения:
  1. Модель: `process → start → task(id="d1", name="Doc шаг") + <documentation>Описание</documentation> → end`;
  2. `POST /api/v1/processes` (multipart) → 201, **version 1** (depId 3033);
  3. повторный `POST` тех же байт → 201, **version 2** (depId 3036);
  4. `GET /api/v1/processes/manualDocProc/bpmn` → `<documentation id="documentation_c56aba2f-…">`
     (UUID отличается от UUID первого деплоя)
- Доказательство:
  - ручной стенд (образ process-engine round-03, Jib):
    ```
    == деплой #1 (модель с <documentation> внутри task):
      version: 1 depId: 3033
    == деплой #2 (те же байты):
      version: 2 depId: 3036
    == id documentation в хранимой модели (случайный UUID?):
       ['<documentation id="documentation_c56aba2f-c559-4edf-a4a3-54f29647716a">']
    ```
  - первый прогон IT: кейс редеплоя смешанной модели (с documentation) упал на
    `version`/`deploymentId` (failsafe-отчёт `AllTaskTypesWaitStateIT.txt`, round-03,
    до правки теста); хранимая XML содержала `documentation_0181d20b-b362-493c-9d72-de6a3195554a`
- Влияние: операционное — при повторных загрузках «того же» XML из UI (bpmn.io вставляет
  `<documentation>`) версии определений растут; на функциональность, состояния задач и
  публикацию событий **не влияет**. Модели **без** `<documentation>` детерминированы
  (IT кейс 4 зелёный)
- Обход: задать явный `id` у `<documentation>` (bpmn.io не делает это автоматически) или
  не редактировать documentation в UI перед повторной загрузкой
- Статус: **open** (minor; не блокирует PASS — требуется согласование менеджера:
  фикс в round-03 / принятие с документированием / отдельная задача; см. Q-TEST-01)
