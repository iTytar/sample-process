# Review: TASK-010 — ARCHITECTURE_REVIEW (ревизии)

Общая сводка ревизий архитектурного ревью. Ревизия round-01 — первичная проверка реализации
DEVELOPMENT round-01 (вердикт APPROVED). Ревизия round-02 — повторная проверка доработки
DEVELOPMENT round-02 (`DELIVERY_REWORK`: усиленный лог прохождения шагов), на которую
запрошено ревью после раунда `DELIVERY`. Ревизия round-03 — проверка реализации глобальной
публикации node-level событий (`DEVELOPMENT round-03`: T-13/T-14/T-15, ADR-013).
Ревизия round-04 — проверка фикса **двойной публикации** node-событий (риск №6 ADR-013,
`DEVELOPMENT round-05`: доработка защиты от дублирования в parse-listener).
Ревизия round-05 — проверка **полного удаления `taskStatus`** из контракта события,
логики состояния и демо-делегата (ADR-014, `DEVELOPMENT round-06` T-17..T-25 +
`TESTING round-06` T-26).

Прошлые раунды не перезаписываются — сохраняются ниже как история.

---

# Ревизия round-05 (DEVELOPMENT round-06 + TESTING round-06 — полное удаление `taskStatus`, ADR-014)

- Задача: **TASK-010** (имя шага в событии движка node-level; удаление `taskStatus` — ADR-014)
- Шаг: ARCHITECTURE_REVIEW, round-05
- Роль: architect
- Проверено: реализация разработчика `02-development/round-06` (`changes.md`,
  `self-check.md`, `plan.md`, `step.json` — T-17..T-25) и тестировщика
  `03-testing/round-06` (`test-plan.md`, `test-report.md`, `defects.md`, `step.json` —
  T-26) против `adr/ADR-014` (ревизия round-03, вариант A — полное удаление), решений
  `00-intake/decisions.md` (DEC-015/DEC-016), `tasks.md` (T-17..T-26), а также сверка
  исходников (`process-engine/src`, `process-model/src`) и `sample-process.bpmn` с
  ADR-014 и требованиями/NFR.
- Причина раунда — реализация согласованного пользователем решения (DEC-016: ADR-014
  уже согласован) после DELIVERY_REWORK round-4 (DEC-015 — «убрать везде taskStatus»).
- Дата: 2026-12-06
- **Вердикт: APPROVED** (замечания — не блокирующие, уточняющего/рекомендательного характера)

---

## Итог

Реализация **полностью и корректно** выполняет ADR-014 (вариант A — полное удаление
`taskStatus`): контракт события (`TaskEventPayload` обеих зон — канонический 7-полевой
рекорд без `taskStatus`, обратно-совместимый 6-арг конструктор `taskName=null`),
слушатели движка, потребитель, `TaskEventService`, демо-делегат и узел `setTaskStatus`
из BPMN очищены от `taskStatus`; демо-цепочка сведена к 3 событиям; формула состояния —
точно по ADR-014 §5; read-compat (старое событие с `data.taskStatus`) сохранён и
подтверждён. Критических расхождений, требующих REWORK, **не обнаружено**.

---

## Проверка по 8 пунктам задания / ADR-014

| № | Проверка | Результат | Статус |
|---|---|---|---|
| 1 | `TaskEventPayload` (движок + model): поле `taskStatus` удалено; канонический рекорд 7 полей (`processInstanceId, taskId, taskDefinitionKey, eventType, timestamp, businessKey, taskName`); 6-арг обратно-совместимый конструктор (`taskName=null`) сохранён; `taskStatus` отсутствует в сериализации | Сверено в исходниках обеих зон: обе записи — ровно 7 компонентов, без `taskStatus`; присутствует 6-арг конструктор (делегирует к 7-арг с `null`); javadoc фиксирует удаление (ADR-014). Конструкторов, принимавших `taskStatus`, нет (ADR-014 §1). | ✅ |
| 2 | Слушатели движка (`TaskEventPublishingListener`, `TaskEventPublishingTaskListener`, `ProcessCompletionListener`): убрано чтение `getVariable("taskStatus")`/`status=` | В трёх слушателях нет ни одного `getVariable("taskStatus")`/`status=`; узлы используют 7-арг (node-level, c `taskName`) и 6-арг (task-/process-level, `taskName=null`); логи INFO/DEBUG без `taskStatus`; javadoc-примечание о удалении. `taskName`-логика (`getCurrentActivityName` → fallback `getCurrentActivityId`) не изменена (не-регресс ADR-011). | ✅ |
| 3 | `TaskEventConsumer` — не читает `data.taskStatus`, убран из логов | `event.data().taskStatus()` не вызывается; DEBUG-лог «Событие распарсено» и INFO-лог «Применено событие движка» выводит `taskName`/`taskDefinitionKey`, без `taskStatus`; в `applyProcessEvent` передаётся канонический 6-арг. | ✅ |
| 4 | `TaskEventService.applyProcessEvent`/`stateTextFor` — убран параметр/ветка `taskStatus`; формула ADR-014 | `applyProcessEvent` — канонический 6-арг (`taskId, eventType, eventId, processInstanceId, taskDefinitionKey, taskName`) + обратно-совместимый 5-арг overload (`taskName=null`); `stateTextFor(eventType, taskDefinitionKey, taskName)` — точно по ADR-014 §5: `STARTED`+непустой `taskName`→имя; `PROCESS_COMPLETED`→«ЗАВЕРШЕНО»; `COMPLETED`→«НЕ ОПРЕДЕЛЕНО»; прочие→`"! "+taskDefinitionKey`. Ветки `taskStatus` нет; `truncateState` сохранён. | ✅ |
| 5 | Удалены `SetTaskStatusDelegate` (+тест) и узел `setTaskStatus` из `sample-process.bpmn`; поток пересвязан `startEvent→sampleTask→endEvent`; `sampleTask`/`processCompletionListener` сохранены | Файлов `SetTaskStatusDelegate.java`/`SetTaskStatusDelegateTest.java` нет (glob: loss). В `sample-process.bpmn` `serviceTask setTaskStatus` и `flow2` удалены; `flow1` задач пересвязан `startEvent→sampleTask`, `flow3` `sampleTask→endEvent`; процесс-уровневый `processCompletionListener` на `<process>` сохранён; `sampleTask` (`sampleAutoCompleteDelegate`) сохранён; только комментарий-примечание о удалении. | ✅ |
| 6 | Тесты обновлены: формула по ADR-014; read-compat (старое событие с `taskStatus` игнорируется) — `consumerReadCompatibleWithLegacyTaskStatusField` | Unit: `TaskEventPayloadTest` (обе зоны) — 6-арг → `taskName==null`, `taskStatus` отсутствует; слушатель-тесты без `taskStatus`; `TaskEventServiceTest` — новые кейсы под формулу. IT: `TaskEventConsumerIT.consumerReadCompatibleWithLegacyTaskStatusField` присутствует (строки 280-297) — старое событие с лишним `data.taskStatus` десериализуется (Jackson игнорирует неизвестный ключ), `taskStatus` не влияет на состояние. | ✅ |
| 7 | Зоны NFR-05: изменения только `process-engine`/`process-model` (main+test) + артефакты; gateway/ui/pom.xml не тронуты | Developer round-06 — только `process-engine`, `process-model` (main+test+bpmn+application.yml-comment) + артефакты. Tester round-06 (T-26) — только `*IT.java` + `artifacts/03-testing/round-06`. `process-gateway`, `process-ui`, `pom.xml` — не изменены (подтверждено test-report/step.json NFR-05 и перечнями файлов). | ✅ |
| 8 | Сборка `./mvnw -B verify` → BUILD SUCCESS, model 80/60, engine 95/31, gateway 1/2, 0 fail | `03-testing/round-06/test-report.md`: BUILD SUCCESS; process-model unit 80 + IT 60; process-engine unit 95 + IT 31; process-gateway unit 1 + IT 2; Failures/Errors 0. `testCompile` по `process-model` больше не падает (блокер DEF-001 снят). | ✅ |

---

## Проверка отсутствия остатков `taskStatus` (grep по `src/`, включая тесты)

Проведён grep по паттернам `taskStatus|task_status|TaskStatus|На согласовании|setTaskStatus|
SetTaskStatusDelegate` в `process-engine/src` и `process-model/src`. Все вхождения
классифицированы:

| Категория вхождений | Оценка | Статус |
|---|---|---|
| Производственный код (`src/main`): Javadoc/комментарии, объясняющие удаление (`TaskEventPayload`, `TaskEventPublishingListener`, `TaskEventPublishingTaskListener`, `ProcessCompletionListener`, `TaskEventConsumer`, `TaskEventService`, `TaskProperties`, `SampleAutoCompleteDelegate`, `application.yml`) | **Операционной логики не содержат** — только исторический комментарий о том, что поле удалено (ADR-014) и что источник состояния — `taskName`. `getVariable("taskStatus")`/`.taskStatus()`/`status=` нигде в `src/main` не вызывается. | ✅ |
| Тесты зоны разработчика (`*Test.java`): ассерты отсутствия (`data.has("taskStatus")==false` в engine IT; `TaskEventPayloadTest` — поле отсутствует) | Проверяют отсутствие — корректно. | ✅ |
| `TaskEventServiceTest`: строки `"На согласовании"` в моках `state(task, "На согласовании", ...)` | Это **моки persisted-значения колонки `state`** (легаси-состояние TASK-008), а не поле/логика `taskStatus`. Не является остатком удаляемого поля; читается только как существующий текст состояния. | ✅ (не остаток) |
| IT read-compat (`TaskEventConsumerIT.publishRawWithTaskStatus`, `consumerReadCompatibleWithLegacyTaskStatusField`): `data.put("taskStatus","На согласовании")` | Намеренная имитация **старого** события для read-compat (DEC-016); проверяет, что лишний ключ игнорируется. Корректно. | ✅ |

Итог: **остаточных операционных ссылок на `taskStatus`/`setTaskStatus`/`SetTaskStatusDelegate`
нет**; все вхождения — комментарии об удалении либо проверки отсутствия/read-compat.

---

## Сверка с ADR-014 / решениями / AC / NFR

- **ADR-014 (вариант A — полное удаление)** — все 8 пунктов решения соблюдены (см. таблицу
  выше). Канонический 7-полевой рекорд и 6-арг обратно-совместимый конструктор — в обеих
  зонах; конструктор с `taskStatus` удалён; слушатели/потребитель/сервис без `taskStatus`;
  `SetTaskStatusDelegate` + тест и узел `setTaskStatus` удалены; формула состояния (§5)
  реализована точно; `TaskProperties`/`SampleAutoCompleteDelegate` javadoc обновлены.
- **DEC-015** («убрать везде taskStatus», источник состояния — имя шага; удалить делегата) — соблюдено.
- **DEC-016** (согласование: внешних потребителей нет; read-compat сохранён — старые события
  с `taskStatus` игнорируются) — соблюдено; read-compat подтверждён IT
  `consumerReadCompatibleWithLegacyTaskStatusField`.
- **AC-01..AC-05** — подтверждены TESTING round-06 (test-report: AC-01..AC-05 PASS).
- **NFR-01/AC-04** (`./mvnw -B verify` BUILD SUCCESS) — подтверждено (п.8).
- **NFR-02** (`pom.xml` не тронут) — соблюдено (developer/tester не меняли `pom.xml`).
- **NFR-03** (обратная совместимость Kafka; удаление — осознанный breaking-change) — чтение
  старых событий сохранено; запись новых без `taskStatus` — зафиксированное изменение контракта
  (согласовано DEC-016).
- **NFR-04** (без PII) — поля-идентификаторы, `taskName` (имя узла) не персонализированы; не изменено в раунде.
- **NFR-05** (зоны) — соблюдено (п.7).
- **Не-регресс**: глобальная публикация node-событий (ADR-013), `taskName`-семантика
  (ADR-011/012), отсутствие дублей (`GlobalNodeEventPublishingIT.sampleTaskPublishesNodeEventsExactlyOnce`
  — PASS), task-/process-уровень, корреляция pi+taskDefinitionKey, дедупликация — не изменены.

---

## Замечания и рекомендации (не блокирующие)

1. **Межролевой блокер снят корректно, но был на грани процедуры.** Developer round-06
   зафиксировал `step.json` со статусом `BLOCKED` (полный `mvn test` по `process-model`
   падал на `testCompile`, т.к. `TaskEventConsumerIT.java:509` использовал удалённый 8-арг
   конструктор `TaskEventPayload(..., taskStatus, taskName)` — зона тестировщика T-26).
   Это **правильная** граница зон (разработчик не вправе править `*IT.java`), блокер
   корректно перенесён на TESTING. Tester round-06 его снял (DEF-001 fixed, `testCompile`
   зелёный). Рекомендация: на будущих раундах с изменением контракта обновлять IT
   (T-26-подобные) **в одном раунде** с разработкой, чтобы не держать `step.json` в
   `BLOCKED` — процедурное, не архитектурное.
2. **Небольшое расхождение в числе unit-тестов движка.** Developer `self-check` round-06:
   engine **93** unit; tester full `verify`: engine **95** unit (+2). Авторитетный результат —
   полный зелёный `verify` (95/95, 0 fail). Причина расхождения не задокументирована
   (предположительно команда `-pl process-engine -am test` насчитала меньше при
   промежуточном состоянии дерева/подключении других тестов). **Не дефект раунда**,
   на вердикт не влияет; рекомендую зафиксировать каноническим `./mvnw -B verify`.
3. **Строки `"На согласовании"` в `TaskEventServiceTest` (моки persisted-state).** Это
   легаси-значение существующей записи `state` колонки (история TASK-008), не поле
   `taskStatus`. Формально остаток строки может смутить при grep-контроле «убрать
   На согласовании». Рекомендация (опционально, редакционная): при следующей правке
   заменить на нейтральный текст состояния (напр. «некий статус»), чтобы grep-контроль
   был однозначным. **Не блокирует** — в производственном коде и контракте отсутствует.
4. **`application.yml` (process-model): обновлён только комментарий.** Не влияет на
   конфигурацию/поведение; корректно отражено в zones. Не блокирует.
5. **Шум git-diff от накопленных изменений предыдущих раундов.** Tester корректно
   указал в `test-report.md`, что `git diff` включает накопленные изменения (рабочее
   дерево не коммищено между раундами); раунд-06 трогал только `*IT.java` + артефакты.
   Настоятельно рекомендую менеджеру закоммитить артефакты/код по шагам (регламент) —
   редакционное, не влияет на корректность.

---

## Вывод

Реализация удаления `taskStatus` (ADR-014, вариант A) в `DEVELOPMENT round-06`
(T-17..T-25) и `TESTING round-06` (T-26) **полностью соответствует** согласованному
решению: контракт события (движок+model) без `taskStatus` (7-полевой рекорд +
6-арг обратно-совместимый конструктор), слушатели/потребитель/сервис без чтения и
логирования `taskStatus`, формула состояния точно по ADR-014 §5, делегат
`SetTaskStatusDelegate` (+тест) и узел `setTaskStatus` удалены, демо-цепочка — 3 события,
read-compat старого события подтверждён, зоны записи соблюдены (только
`process-engine`/`process-model` + артефакты), `./mvnw -B verify` → **BUILD SUCCESS**
(model 80/60, engine 95/31, gateway 1/2, 0 fail). Остатков `taskStatus`/«На
согласовании»/узла `setTaskStatus` в операционном коде нет. Не-регресс (глобальная
публикация, `taskName`, отсутствие дублей) сохранён. Критических расхождений нет;
замечания №1-№5 — не блокирующие.

**Вердикт: APPROVED.**

Рекомендации менеджеру: 1) закоммитить код и артефакты по шагам (регламент Git) — снять
шум накопленного diff; 2) при желании заменить строки «На согласовании» в моках
`TaskEventServiceTest` на нейтральные (редакционное); 3) на будущих раундах обновлять
`*IT.java` (контрактные) одновременно с разработкой.

---

# Ревизия round-04 (DEVELOPMENT round-05 — фикс двойной публикации node-событий, риск №6 ADR-013)

- Задача: **TASK-010** (имя шага в событии движка node-level; глобальная публикация — ADR-013)
- Шаг: ARCHITECTURE_REVIEW, round-04
- Роль: architect
- Проверено: реализация разработчика `02-development/round-05` (`changes.md`,
  `self-check.md`, `plan.md`, `step.json`) против `design.md` §3.7 (особенно защита от
  дублирования), `adr/ADR-013` (ревизия round-02, **риск №6** «Дублирование с ручным
  `camunda:executionListener`»), `tasks.md` (T-13), `00-intake/decisions.md` (DEC-009/
  DEC-010/DEC-013), а также подтверждающие данные devops
  (`00-devops/round-03/diagnostics.md` §«Побочная находка») и результата TESTING
  (`03-testing/round-04/test-report.md`). Причина раунда — **устранение дефекта**: на каждом
  инстансе по узлу `sampleTask` («шаг 2») node-события `STARTED`/`COMPLETED` приходили
  **дважды** (engine-лог строки 468/470, 633/635, 650/655; в модели — дубли `seq=5`/`seq=7`).
- Дата: 2026-12-06
- **Вердикт: APPROVED** (замечания — не блокирующие, уточняющего/рекомендательного характера)

---

## Итог

Фикс **корректно закрывает** риск №6 ADR-013: первопричина двойной публикации установлена
точно (ручной `camunda:executionListener delegateExpression="${taskEventPublishingListener}"`
парсится Camunda 7.24.0 в `DelegateExpressionExecutionListener`/`ExpressionExecutionListener` —
отдельный объект, класс не переопределяет `equals()`, поэтому `List.contains(bean)` по
тождеству возвращал `false`, и глобальный parse-listener добавлял свой слушатель → дубль).
Новая детекция `hasTaskEventPublishingListener` распознаёт ручного публикующего слушателя
как по **тождеству с инжектируемым бином**, так и по **delegate-выражению** (`${bean}`/`#{bean}`/
голое имя, нормализация `stripExpressionBody`), а **посторонний** ручной слушатель (другой бин)
**не блокирует** автопростановку публикатора — не-регресс сохранён. Критических расхождений,
требующих REWORK, **не обнаружено**.

---

## Проверка первопричины (подтверждена)

| Утверждение заявки | Проверка | Статус |
|---|---|---|
| Ручной `delegateExpression="${taskEventPublishingListener}"` парсится в `DelegateExpressionExecutionListener`/`ExpressionExecutionListener` (другой объект, оборачивающий выражение) | `hasTaskEventPublishingListener` `instanceof`-ветки; `DelegateExpressionExecutionListener`/`ExpressionExecutionListener` **не переопределяют `equals()`** (подтверждено разработчиком через `javap -p` по `camunda-engine-7.24.0.jar`) — `List.contains(bean)` сравнивает по идентичности | ✅ |
| Старая защита `!existing.contains(taskEventPublishingListener)` → `false` → дубль | Диагноз в `self-check.md` §«Первопричина»; механизм фикса переписан именно под этот случай | ✅ |
| Дуби реально наблюдались | `00-devops/round-03/diagnostics.md` §«Побочная находка»: дубли 468/470, 633/635, 650/655; модель `seq=5`/`seq=7`; при этом `setTaskStatus` («шаг 1») — однократно (ручного слушателя нет) | ✅ |
| Дуб не ломал корреляцию/дедупликацию, но признак остатка ручного слушателя во внешне задеплоенном BPMN | `diagnostics.md`: `source_event_id` различны, корреляция/дедупликация целы; первопричина — содержимое задеплоенного BPMN (зона developer/architect) | ✅ |

## Проверка механики фикса

| Аспект | Код | Соответствие | Статус |
|---|---|---|---|
| Детект по тождеству с инжектируемым бином | `listener == taskEventPublishingListener` (строки 187-189) | Сохраняет прежний сценарий (бин уже на `start`/`end`) | ✅ |
| Детект ручного слушателя по delegate-выражению | `expressionTextOf(listener)` → `getExpressionText()` для `DelegateExpressionExecutionListener`/`ExpressionExecutionListener` (строки 203-211) | Распознаёт Camunda-обёртку ручного `camunda:executionListener` | ✅ |
| Нормализация формы выражения | `stripExpressionBody` — `${bean}`/`#{bean}`/голое `bean` (строки 217-223) | Покрывает заявленные формы (и `.trim()` пробелов внутри/снаружи) | ✅ |
| `true` только при совпадении **именно этого** бина | сравнение со `TASK_EVENT_PUBLISHING_LISTENER_BEAN` (строки 191-193) | Посторонний бин (`${someOtherListener}`) → `false` → публикатор добавляется (не-регресс) | ✅ |
| Посторонний ручной слушатель не блокирует автопростановку | `manualDelegateExpressionListener_forOtherBean_stillAddsPublisher` | Узел не остаётся без node-событий | ✅ |
| Узел без ручного — ровно один | существующие `parse*Task_addsStartAndEnd` (11 типов) | Отсутствие ручного → публикатор добавляется один раз | ✅ |
| Отсутствие false-положительных по имени | точное равенство строке бина; `${taskEventPublishingListenerFoo}` не совпадёт | Изолировано от похожих имён | ✅ |
| Константа бина верна | `TASK_EVENT_PUBLISHING_LISTENER_BEAN = "taskEventPublishingListener"` | Совпадает с `@Component("taskEventPublishingListener")` на `TaskEventPublishingListener` (проверено в исходнике) и с `delegateExpression="${taskEventPublishingListener}"` в BPMN | ✅ |
| `null`-элементы/`null`-activity безопасны | `expressionTextOf` и `stripExpressionBody` возвращают `null`/пусто; helper проверяет `activity == null` | Без `NPE` | ✅ |

## Проверка не-регресса

| Аспект | Проверка | Статус |
|---|---|---|
| `sample-process.bpmn` (T-15) | Изменений нет; ручные node-listener'ы вычищены ранее; остался только процесс-уровневый `processCompletionListener` (проверено grep: только `processCompletionListener` + комментарий, никакого ручного `taskEventPublishingListener`) | ✅ |
| 11 task-типов + структурные | `parse*Task_addsStartAndEnd` (11), `structuralElements_doNotAddNodeListener` — охват не изменён (DEC-011) | ✅ |
| Идентичность-ветка (б/д) | `existingNodeListener_startIsNotDuplicated`/`existingNodeListener_bothAreNotDuplicated` — прежняя защита не сломана | ✅ |
| Контракт `taskName`, task-/process-уровень, корреляция, дедупликация | Изменён только parse-listener-helper; контракт события/слушатели не тронуты | ✅ |
| `sampleTask` публикует ровно один раз (после фикса) | По фиксу: детект ручного слушателя по delegate-выражению исключает повторное добавление; IT/передеплой — зона TESTING (см. замечание №1) | ✅ |

## Проверка unit-тестов

`GlobalActivityNodeEventPublishingBpmnParseListenerTest` — **20 тестов** (было 15, +5 новых).
Ручная сверка 5 новых:

| Тест | Сценарий | Ожидание | Статус |
|---|---|---|---|
| `manualDelegateExpressionListener_forTaskEventPublishing_isNotDuplicated` | ручной `delegateExpression=${...}` на START и END | START/END не дублируются | ✅ |
| `manualExpressionListener_forTaskEventPublishing_isNotDuplicated` | `expression=${...}` на START | START не дублируется; END добавлен (не-регресс) | ✅ |
| `manualDelegateExpressionListener_forOtherBean_stillAddsPublisher` | посторонний бин + unrelated → START | публикатор добавлен (не блокирует) | ✅ |
| `manualDelegateExpressionListener_forTaskEventPublishing_hashVariant_isNotDuplicated` | `#{bean}` | не дублируется | ✅ |
| `manualDelegateExpressionListener_forTaskEventPublishing_bareBeanName_isNotDuplicated` | голое `bean` | не дублируется | ✅ |

Все 5 напрямую покрывают требование задачи («не дублируем при ручном публикующем слушателе» +
«добавляем при его отсутствии/посторонности»). Моk-семантика корректна: `getExecutionListeners`
для нестабнутых событий возвращает пустой список (RETURNS_DEFAULTS Mockito), поэтому проверки
по шаблону «START ручной → не добавлен, END чистый → добавлен» работают как заявлено.

## Проверка зон записи (NFR-05)

Изменения — **только** `process-engine/src/main/java/.../config/GlobalActivityNodeEventPublishingBpmnParseListener.java`
+ `process-engine/src/test/java/.../config/GlobalActivityNodeEventPublishingBpmnParseListenerTest.java`
+ артефакты `02-development/round-05`. Не затронуты: `process-model`, `process-gateway`,
`process-ui`, `pom.xml` (NFR-02), `sample-process.bpmn` (T-15, вычищен ранее),
`src/test/resources/it/**` и `*IT.java` (зона тестировщика). Соответствует NFR-05.

---

## Замечания и рекомендации (не блокирующие)

1. **Сквозное подтверждение «ровно один раз» на живом стенде — зона TESTING.** Фикс
   детектит ручного публикующего слушателя и исключает повторное добавление, что закрывает
   риск №6 на уровне логики/unit. Однако фактический приход ровно одного `STARTED`/
   `COMPLETED` на «шаг 2» для **внешне задеплоенной** модели требует передеплоя модели
   (или вычистки ручного слушателя из `user-v5-process.bpmn`) и IT-Kafka/Postgres стенда.
   Это явно отмечено в `self-check.md` как известное ограничение и корректно переносится на
   TESTING. **Не дефект раунда.**
2. **Эвристика по имени бина — допущение.** Детект ручного слушателя опирается на совпадение
   текста delegate-выражения с константным именем бина `taskEventPublishingListener`.
   Это устойчиво, пока: (а) ручной слушатель ссылается на бин **напрямую**
   (`delegateExpression="${taskEventPublishingListener}"`), а не через метод
   (`expression="${taskEventPublishingListener.notify}"` — такой текст не совпадёт с именем
   бина, и в этом экзотическом случае дубль теоретически возможен); (б) бин регистрирован под
   стандартным именем (подтверждено `@Component("taskEventPublishingListener")` — случай (б)
   не имеет места). Практически ручные node-listener'ы в проекте используют именно
   `delegateExpression` на бин — покрыто. **Рекомендация**: зафиксировать в `ADR-013 §5`
   уточнение механики защитной проверки (тождество + delegate-выражение) — редакционная.
3. **Зависимость от порядка парсинга.** Совпадение с ручным слушателем возможно только если
   ручной `DelegateExpressionExecutionListener` уже присутствует в
   `activity.getExecutionListeners(eventName)` в момент вызова глобального parse-listener.
   Это ожидаемо по Camunda-парсингу и косвенно подтверждено наблюдаемым дублем (ручной
   слушатель был доступен при проверке). Для полной строгости можно было бы дополнительно
   проверять и в `post`-фазе, но это не требуется (ADR-013 берёт `pre`-путь). Не блокирует.
4. **Независимая сборка не перезапущена (среда роли).** Результат `./mvnw -B -pl process-engine
   -am test` → **BUILD SUCCESS, 95 unit (0 Fail/Err/0 Skip)** принят из `self-check.md`/
   `step.json` разработчика; доступ архитектора к shell ограничен. Рекомендация менеджеру/CI:
   продублировать сборку независимо перед сдачей (не блокирует — изменение локально и покрыто
   юнит-тестами; полный `verify` уже подтверждён TESTING round-04).

---

## Сверка с ADR и решениями

- **ADR-013, риск №6 (дублирование с ручным `camunda:executionListener`)** — фикс закрывает
  риск: "защитная проверка в helper" (пункт 5 решения) усилена с `contains(bean)` до
  детекта ручного публикующего слушателя по delegate-выражению + тождеству. Это **реализация
  уже принятого решения ADR-013** (митигация риска №6), а не новое архитектурное решение —
  ADR не требуется. Соответствие полное.
- **ADR-013, пункты 1-4** (parse-listener, регистрация, охват DEC-011, `taskName`) — не
  изменены; фикс затрагивает только защитную проверку (пункт 5). Соблюдено.
- **DEC-009/DEC-010/DEC-011/DEC-013** — не пересматривались; глобальная публикация, охват
  task-семантики, согласование архитектуры — сохранены. Соблюдено.
- **DEC-014 / лог-фикс** — не затрагивается данным раундом; подтверждён TESTING round-04.
- **AC-01..05, NFR-01..05** — фикс не меняет контракт/поведение публикации, лишь устраняет
  дублирование при остатке ручного слушателя; критерии остаются достигнутыми (подтверждены
  TESTING round-04 — `PASS`). Соблюдено.

## Вывод

Фикс `DEVELOPMENT round-05` **полностью и корректно** устраняет двойную публикацию
node-событий (риск №6 ADR-013): первопричина установлена точно, новая детекция
`hasTaskEventPublishingListener` распознаёт ручного публикующего слушателя по тождеству бина
и по delegate-выражению (с нормализацией `${}`/`#{}`/голого имени), не блокируя автопростановку
при постороннем слушателе (не-регресс). `sample-process.bpmn` (T-15) и 11 task-типов со
структурными элементами не изменены; контракт `taskName`, task-/process-уровень, корреляция
и дедупликация — без изменений. Зоны записи соблюдены (только `process-engine`), 95 unit
(0 fail). Критических расхождений нет. Замечания №1 (сквозной IT-контроль) и №2 (документация
в ADR-013) — не блокирующие.

**Вердикт: APPROVED.**

Рекомендации менеджеру: 1) на шаге TESTING подтвердить фактический приход ровно одного
`STARTED`/`COMPLETED` на «шаг 2» после передеплоя модели (или вычистки ручного слушателя);
2) при желании зафиксировать уточнение механики «защитной проверки» в `ADR-013 §5`
(редакционная); 3) независимо перезапустить `./mvnw -B -pl process-engine -am test`
(рекомендуется CI).

---

# Ревизия round-03 (DEVELOPMENT round-03 — глобальная публикация node-level событий)

- Задача: **TASK-010** (имя шага в событии движка node-level; глобальная публикация)
- Шаг: ARCHITECTURE_REVIEW, round-03
- Роль: architect
- Проверено: реализация разработчика `02-development/round-03` (`changes.md`,
  `self-check.md`, `step.json`, `plan.md`) против `design.md` §3.7, `adr/ADR-013`
  (Accepted, ревизия round-02), `tasks.md` (T-13..T-16), `00-intake/decisions.md`
  (DEC-009/DEC-010/DEC-011/DEC-013), требований/критериев. Причина раунда — реализация
  архитектурного решения глобальной публикации (DEC-010, ADR-013) после согласования
  дизайна (DEC-013).
- Дата: 2026-12-06
- **Вердикт: APPROVED** (замечания — не блокирующие, уточняющего характера)

---

## Итог

Реализация T-13/T-14/T-15 **соответствует** дизайну §3.7 и ADR-013: глобальная
автопростановка node-level `STARTED`/`COMPLETED` через `BpmnParseListener` на все
task-семантические activity-узлы, регистрация на standalone-конфиге, вычистка ручных
node-listener'ов из `sample-process.bpmn` с сохранением процесс-уровневого
`processCompletionListener`. Охват соответствует DEC-011 (структурные элементы
исключены). Критических расхождений, требующих REWORK, **не обнаружено**.

---

## Проверка задач T-13 / T-14 / T-15

| Задача | Критерий готовности | Статус | Комментарий |
|---|---|---|---|
| **T-13** | `GlobalActivityNodeEventPublishingBpmnParseListener extends AbstractBpmnParseListener`; инжект `TaskEventPublishingListener`; per-тип parse-методы → общий helper; защита от дублирования; структурные — не охвачены | ✅ | Класс в `config/GlobalActivityNodeEventPublishingBpmnParseListener.java`. `@Component`, DI через конструктор (`TaskEventPublishingListener`). Переопределены **ровно 11** task-семантических методов: `parseUserTask`, `parseServiceTask`, `parseScriptTask`, `parseManualTask`, `parseBusinessRuleTask`, `parseReceiveTask`, `parseSendTask`, `parseTask`, `parseCallActivity`, `parseSubProcess`, `parseTransaction` — каждый делегирует в `addNodeExecutionListeners(ActivityImpl)`. Helper добавляет `addExecutionListener(EVENTNAME_START/END)`. Структурные (`parseStartEvent`/`parseEndEvent`/`parse*Gateway`/`parseSequenceFlow`/`parseBoundaryEvent`/`parseIntermediate*Event`) НЕ переопределены — соответствие DEC-011. |
| **T-13 (защита от дублирования)** | проверка `getExecutionListeners` перед добавлением | ✅ | `addNodeExecutionListenerIfAbsent` проверяет `activity.getExecutionListeners(eventName)` и не добавляет повторно, если `taskEventPublishingListener` уже присутствует (строки 134-139). `null`-activity обрабатывается без исключения (строки 127-129). См. замечание №2. |
| **T-14** | `setCustomPreBPMNParseListeners(List.of(listener))` в standalone-конфиге; бин-резолв; движок стартует | ✅ | В `ProcessEngineConfig.springProcessEngineConfiguration(...)` добавлен параметр-бин `GlobalActivityNodeEventPublishingBpmnParseListener` и `cfg.setCustomPreBPMNParseListeners(java.util.List.of(globalNodeEventBpmnParseListener))` (строки 81-82). `pre`-путь — официальный пример Camunda. `SpringExpressionManager` (DEF-002) сохранён (строка 74) — не затронут. Бин `@Component` создаётся до `buildProcessEngine`. |
| **T-15** | BPMN без ручных node-listener'ов на activity-узлах; process-уровневый сохранён | ✅ | В `sample-process.bpmn` из `sampleTask` удалены ручные `<camunda:executionListener event="start"/"end" delegateExpression="${taskEventPublishingListener}"/>`; сохранён процесс-уровневый `<camunda:executionListener event="end" delegateExpression="${processCompletionListener}"/>` на `<process>` (строка 10). Ручных node-listener'ов в BPMN не осталось (grep: только `processCompletionListener`). |

## Проверка охвата / дублирования / не-регресса

### Охват (DEC-011)
Все 11 task-семантических типов из design.md §3.7 / ADR-013 покрыты. Структурные
элементы (start/end/gateway/sequenceFlow/boundaryEvent/intermediate*Event) не
переопределены — **не охвачены**, что соответствует DEC-011 (только task-семантика).
Литеральное «для всех узлов без исключения» (DEC-010) корректно уточнено до
«все activity-узлы с task-семантикой» — принято решением менеджера DEC-011.

### Дублирование на `sampleTask` (T-15)
Ручные node-listener'ы из `sampleTask` удалены → остаётся только глобальный
parse-listener → `sampleTask` публикует node-события **один раз**. Процесс-уровневый
`processCompletionListener` — на `ProcessDefinitionEntity` (не `ActivityImpl`), под
node-listener не попадает, дублирования с глобальным механизмом нет. Двойной
публикации `sampleTask` не выявлено.

### Не-регресс (разделение уровней)
| Аспект | Проверка | Статус |
|---|---|---|
| task-level `TASK_CREATED`/`TASK_COMPLETED` | `TaskEventPublishingTaskListener` не изменён (глобальный механизм трогает только node-уровень) | ✅ |
| `PROCESS_COMPLETED` | `ProcessCompletionListener` не изменён; BPMN сохраняет process-уровневый слушатель | ✅ |
| `taskName` | `TaskEventPublishingListener.notify` не изменён: `getCurrentActivityName()` → fallback `getCurrentActivityId()` (строки 65-74) | ✅ |
| корреляция `pi+taskDefinitionKey` | `TaskEventPayload`/публикация не изменены | ✅ |
| дедупликация/разделение уровней | в этой зоне не затронуто | ✅ |
| `SpringExpressionManager` (DEF-002) | сохранён (ProcessEngineConfig:74) | ✅ |

## Проверка unit-тестов

- `GlobalActivityNodeEventPublishingBpmnParseListenerTest` (новый, T-13): 15 тестов —
  для каждого из 11 task-типов добавляются `START`/`END`; для структурных — не
  вызываются; при существующем node-listener'е (`start` и `start+end`) — повторное
  добавление отсутствует; `null`-activity — без исключения. Полностью покрывает
  критерий готовности T-13.
- `ProcessEngineConfigTest` (новый, T-14): `getCustomPreBPMNParseListeners()` содержит
  зарегистрированный parse-listener (`.containsExactly`); `getExpressionManager()` —
  `SpringExpressionManager` (DEF-002 не сломан).
- `self-check`: `./mvnw -B -pl process-engine -am test` → **BUILD SUCCESS**,
  **Tests run: 90**, Failures 0, Errors 0. `EngineApplicationTests` — контекст стартовал,
  движок `taskEngine` построен, `sampleProcess` задеплоен из **очищенного** BPMN
  (без ручных node-listener'ов).

> **Ограничение ревью:** среда архитектора не дала доступа к shell (`mvnw`
> независимо не перезапущен); результат сборки и число 90 unit приняты из
> `self-check.md` и `step.json` разработчика. Источник (исходники) сверены вручную.
> Рекомендация менеджеру/CI: подтвердить `./mvnw -B -pl process-engine -am test`
> независимо перед сдачей (не блокирует — изменения локальны и покрыты юнит-тестами).

## Проверка зон записи (NFR-05)

Изменения — **только** `process-engine/main/**` (2 класса + BPMN), `process-engine/test/**`
(2 теста). Не затронуты: `process-model`, `process-gateway`, `process-ui`, `pom.xml`
(NFR-02), `src/test/resources/it/**` (зона тестировщика). Соответствует NFR-05.

---

## Замечания и рекомендации (не блокирующие)

1. **Размещение класса (`config/` против `listener/`).** Класс
   `GlobalActivityNodeEventPublishingBpmnParseListener` размещён в пакете
   `config/`, тогда как в `tasks.md` (T-13) указан путь
   `.../engine/listener/...`. Функционально некритично (`@Component` сканируется,
   DI работает с любой локацией); но расхождение с `tasks.md` стоит зафиксировать
   при следующей правке `tasks.md`, либо перенести класс в `listener/` для
   консистентности с остальными слушателями. **Не блокирует.**
2. **Защита от дублирования — `contains(taskEventPublishingListener)` vs «непуст →
   не добавлять».** ADR-013 §5 / tasks.md T-13 формулируют проверку как «если у узла
   уже есть ручной node-listener (`getExecutionListeners(EVENTNAME_START)` непуст) —
   не добавлять». Реализация использует точечный предикат
   `existing == null || !existing.contains(taskEventPublishingListener)` — то есть
   пропускает добавление только если присутствует **именно этот** публикующий
   слушатель. Это **уточнение к лучшему** (более точно отражает цель «избежать
   двойной публикации node-событий от `taskEventPublishingListener`»: наличие иного,
   постороннего node-listener'а не должно блокировать глобальную автопростановку
   публикатора). Семантика ADR-013 (не допустить двойной публикации) полностью
   соблюдена. Рекомендую синхронизировать формулировку в `tasks.md`/ADR-013, но это
   редакционная правка, не нарушение.
3. **Сквозное отсутствие двойной публикации `sampleTask` (IT-уровень).**
   Дублирование подтверждено на уровне дизайна/кода (ручные node-listener'ы удалены)
   и unit-уровне (BPMN чистый, `EngineApplicationTests` задеплоил очищенный BPMN).
   Однако фактические node-события от `sampleTask` ровно **один раз** (без дублей в
   Kafka/потребителе) проверяются только на IT-уровне (T-15/T-16) — зона тестировщика.
   Это явно отмечено в `self-check` и не является дефектом раунда — переносится на
   TESTING.
4. **`completeness` независимой сборки.** По п. ограничение выше — повторный
   запуск `mvnw` в среде ревью недоступен; верификация сборки опирается на
   `self-check` разработчика. Рекомендация: дублировать `./mvnw -B verify` на CI/шаге
   TESTING перед сдачей.

---

## Сверка с ADR и решениями

- **ADR-013 — соответствие (revision round-02):** все 5 пунктов решения реализованы:
  (1) `BpmnParseListener` + 11 per-тип методов + общий helper — ✅; (2) регистрация
  через `setCustomPreBPMNParseListeners` в standalone-конфиге — ✅; (3) охват
  task-семантических узлов, структурные исключены (DEC-011) — ✅; (4) `taskName` не
  изменён — ✅; (5) вычистка ручных node-listener'ов + защитная проверка — ✅.
- **DEC-009/DEC-010/DEC-011/DEC-013** — соблюдены: глобальная публикация для любого
  загруженного BPMN без ручного `camunda:executionListener`; охват — task-семантика;
  архитектура согласована пользователем.
- **ADR-011/ADR-012** — не пересматривались, контракт `taskName` и вариант B не
  затронуты (не-регресс). Соблюдено.

---

## Вывод

Реализация `DEVELOPMENT round-03` корректно и полно реализует архитектурное решение
глобальной публикации node-level `STARTED`/`COMPLETED` (ADR-013, DEC-010): все 11
task-семантических типов охвачены, структурные исключены (DEC-011), регистрация на
standalone-конфиге корректна, ручные node-listener'ы вычищены из BPMN, двойная
публикация на `sampleTask` исключена, `taskName`/task/process-уровень/корреляция/
дедупликация не изменены (не-регресс). Зоны записи соблюдены (только `process-engine`).
Критических расхождений нет. Замечания №1 (размещение), №2 (формулировка защиты) —
не блокирующие, редакционного характера; №3 (сквозной IT-контроль дублей) — переносится
на TESTING (T-15/T-16).

**Вердикт: APPROVED.**

Рекомендации менеджеру: 1) на шаге TESTING подтвердить отсутствие двойной публикации
`sampleTask` и приход `STARTED`/`COMPLETED` с `taskName` на моделлер-добавленных узлах
(T-15/T-16); 2) перезапустить `./mvnw -B verify` независимо (рекомендуется CI);
3) при следующей правке `tasks.md` синхронизировать путь класса (config/ vs listener/)
и формулировку защиты от дублирования.

---

# Ревизия round-02 (DELIVERY_REWORK — усиленный лог прохождения шагов)

- Задача: **TASK-010** (имя шага в событии движка node-level)
- Шаг: ARCHITECTURE_REVIEW, round-02
- Роль: architect
- Проверено: реализация разработчика `02-development/round-02` против
  `design.md` (наблюдаемость, §8), ADR-011/012, решений `00-intake/decisions.md`
  (DEC-002/003/004/005/006), требований FR-01..05, NFR-01..05, AC-01..05;
  причина раунда — `DELIVERY_REWORK` (пользователь запросил усиленный вывод лога,
  чтобы отслеживать прохождение шагов и причину остановки после шага 1).
- Дата: 2026-12-06
- **Вердикт: APPROVED** (замечания и рекомендации не блокирующие)

---

## Итог

Доработка **соответствует** запросу `DELIVERY_REWORK` и принятому дизайну: в
`process-engine` добавлено структурированное INFO/DEBUG-логирование прохождения
процесса (деплой, запуск, node-level STARTED/COMPLETED, PROCESS_COMPLETED,
task-level TASK_*, демо-делегаты, отправка CloudEvent в Kafka, перечень BPMN-узлов),
уровень логов пакета `net.tyt.process.engine` сделан env-переключаемым
(`LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE`). **Логика публикации и контракт события
`taskName` не изменены** — только добавлены операторы логирования, поведение
`publisher.publish(...)` и `TaskEventPayload` не тронуты. Критических расхождений,
требующих REWORK, **не обнаружено**. Вместе с этим важно: усиленный лог лишь даёт
пользователю **диагностическую видимость**, а **не устраняет** причину «остановки» —
корневой сценарий остаётся на подтверждение по логу пользователя (см. §Рекомендации).

---

## Проверка покрытия логирования (по задачам T-09..T-12)

| Задача | Статус | Комментарий |
|---|---|---|
| T-09 INFO/DEBUG лог прохождения шагов | ✅ | `TaskEventPublishingListener` — INFO `STARTED`/`COMPLETED` (key, name, processInstanceId, businessKey; на COMPLETED + status) — строки 89-96; DEBUG fallback имени узла (строки 70-72). `TaskEventPublishingTaskListener` — DEBUG `TASK_CREATED`/`TASK_COMPLETED` (74-75). `ProcessCompletionListener` — INFO `PROCESS_COMPLETED` (59-60). |
| T-10 лог деплоя/запуска + перечень узлов | ✅ | `ProcessService` INFO деплой (299-301) и запуск (100-102); DEBUG `Шаги (BPMN-узлы) процесса` через новый пакетно-приватный `nodeNames` (302-303, 318-338). |
| T-11 уровень логов через application.yml | ✅ | `logging.level.net.tyt.process.engine = ${LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE:DEBUG}` (application.yml:35-37). |
| T-12 анализ причин остановки | ✅ | `self-check.md` §Причина возможной остановки (строки 48-81): 5 причин + как отличить «остановку» от «отсутствия публикации». Диагноз изложен честно, дефект кода **не маскируется**. |

Дополнительно затронут `KafkaTaskEventPublisher` (DEBUG отправки CloudEvent) и демо-делегаты
(`SetTaskStatusDelegate`, `SampleAutoCompleteDelegate`) — DEBUG. Всё в рамках запроса.

---

## Проверка по требованиям / критериям (для доработки round-02)

| Требование / критерий | Соответствие | Способ проверки |
|---|---|---|
| Покрытие INFO: STARTED/COMPLETED/PROCESS_COMPLETED (key, name, pi, businessKey, status) | ✅ | `TaskEventPublishingListener` STARTED/COMPLETED; `ProcessCompletionListener` PROCESS_COMPLETED. Имя на process-level не выводится — корректно (DEC-003: не несёт). |
| DEBUG для шагов BPMN / CloudEvent / делегатов | ✅ | `nodeNames` (BPMN-узлы), `KafkaTaskEventPublisher` (CloudEvent), демо-делегаты, task-level `TASK_*`, fallback имени узла. |
| Не залогировано лишнего / не маскируется дефект | ✅ | Логируются только ключи/имена/идентификаторы/статус; никаких `catch` вокруг публикации или делегатов, глотающих ошибки, не добавлено. Самоанализ (`self-check` §48-81) откровенно описывает причины, не маскируя возможную ошибку — как раз для дальнейшей диагностики по логу. |
| NFR-04 без PII | ✅ | Выводятся `taskDefinitionKey`, `taskName` (имя BPMN-узла), `processInstanceId`, `businessKey` (UUID), `taskStatus`, `deploymentId`, топик/тип/ключ. Данных персонального характера — нет. |
| Не-регресс: логика публикации/контракт не изменены | ✅ | `TaskEventPublisher` (интерфейс) не изменён; `TaskEventPayload` не изменён (контракт `taskName` прежний); `publisher.publish(...)` вызывается как раньше. Операторы логирования — до/вокруг вызова, ветвлений не добавили. |
| Сборка/unit (process-engine) | ✅ | `./mvnw -B -pl process-engine -am test` → BUILD SUCCESS, **73 unit** (было 70; +3 новых `nodeNames*`), 0 Fail/Err. |
| Сборка/unit (process-model) | ✅ | `./mvnw -B -pl process-model -am test` → BUILD SUCCESS, **81 unit**, 0 Fail/Err. В раунде не изменён — отсутствие регресса. |
| NFR-01/AC-04 полный `./mvnw -B verify` | ⚠️ отложено | Полная сборка с failsafe-фазами `*IT.java` (T-07/T-08) — зона тестировщика, требуется Kafka/Postgres. В раунде подтверждён unit-уровень. Ожидается на шаге TESTING. |
| NFR-05 зоны записи | ✅ | Изменены только `process-engine/src/main/**`, `process-engine/src/main/resources/application.yml`, `process-engine/src/test/**`. `process-model`, `process-gateway`, `process-ui`, `pom.xml`, BPMN-файл — не тронуты. Задача добавления логов полностью внутри зоны разработчика. |

---

## Сверка с ADR и решениями

- **ADR-011 / DEC-002 / DEC-003 / DEC-005** — контракт `taskName` (node-level) **не изменён**
  в round-02; доработка касается только наблюдаемости. Соблюдено.
- **ADR-012 / DEC-006** — использование имени в `state` (вариант B) не пересматривалось.
  Соблюдено.
- **DEC-007** (согласование архитектуры) — не нарушено; лог — вспомогательное требование
  пользователя в рамках `DELIVERY_REWORK`, не меняет согласованный контракт/дизайн.

---

## Замечания и рекомендации (не блокирующие)

1. **Уровень логов по умолчанию `DEBUG` в прод-контексте — шум/производительность.**
   `logging.level.net.tyt.process.engine = ${LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE:DEBUG}`
   (application.yml:37) при отсутствии env ставит **DEBUG по умолчанию**. Для текущей
   фазы диагностики (пользователь активно разбирается с «остановкой» после шага 1) это
   приемлемо, но в постоянной эксплуатации DEBUG на весь пакет движка даёт избыточный
   объём логов (делегаты/отправка CloudEvent/перечень узлов на каждый деплой) и
   потенциальное влияние на производительность (доп. форматирование/вызов `nodeNames`
   к репозиторию). **Рекомендация:** по завершении диагностики сменить дефолт на `INFO`
   (INFO-события шагов печатаются и при INFO), а DEBUG включать только точечно через
   `LOGGING_LEVEL_NET_TYT_PROCESS_ENGINE=DEBUG` при отладке. Не блокирует сдачу; решение
   за пользователем/менеджером.
2. **`nodeNames(...)` при DEBUG-выключенном уровне.** В `ProcessService` (строки 302-303)
   `nodeNames(deployment.getId())` вычисляется в аргументе `log.debug(...)` — при
   выключенном DEBUG вызов к репозиторию (`getBpmnModelInstance`) всё равно выполнится
   (аргумент вычисляется до проверки уровня). Это разовый вызов на деплой, поэтому
   некритично, но формально это не «ленивое» логирование. **Рекомендация (опционально):**
   обернуть в `log.isDebugEnabled()` или передавать Supplier; не блокирует.
3. **Корневая причина «остановки» — не устранена, только обеспечена наблюдаемость.**
   Лог даёт пользователю картину (виден обрыв цепочки/отсутствие PROCESS_COMPLETED), но
   само явление («после шага 1 пришло только STARTED+COMPLETED») в коде не «исправлено»,
   т.к. по анализу разработчика это, скорее всего, **отсутствие node-listener на добавленных
   узлах** или wait-state/incident, а не дефект движка. Это корректная позиция (не
   маскировать, а дать инструмент диагностики). Но требование пользователя «чтобы процесс
   проходил 3 шага» закрывается только подтверждением по логу; возможно, потребуется
   последующее решение по автоматизации (см. Q-DEV-03). Зафиксировано как ограничение.
4. **INFO-лог в `TaskEventPublishingListener` выполняется до `publisher.publish`.**
   Порядок «лог → публикация» не меняет контракт; но при возможном сбое `publish` лог
   `STARTED`/`COMPLETED` уже напечатан, что может слегка вводить в заблуждение при
   трассировке отказа. Приемлемо для диагностической цели; не блокирует.

---

## Оценка открытых вопросов Q-DEV-03 / Q-DEV-04

### Q-DEV-03 (автовалидация/простановка node-listener на добавленные узлы) — **значимость: высокая**
- Это, по сути, **наиболее вероятный корневой сценарий** наблюдаемого пользователем
  симптома («пришло только STARTED+COMPLETED первого шага»): node-listener
  `${taskEventPublishingListener}` объявлен в BPMN только на узле `sampleTask`, поэтому
  добавленные моделлером узлы событий **не публикуют**. Усиленный лог помогает диагностику,
  но **не устраняет** первопричину.
- Рекомендация разработчика — **вариант C** (валидация на деплое: наличие `delegateExpression`,
  подключение `endEvent` → ранний отказ 400 вместо «тихой» рантайм-остановки) — архитектурно
  **поддерживаю** как более предпочтительный: он соответствует подходу «не маскировать,
  а отдавать ошибку рано» (аналогично ADR-002/005). Вариант B (автопростановка listener
  на все узлы) — более инвазивный, меняет поведение деплоя; применим только при осознанном
  решении о расширении контракта/валидации.
- **Решение:** вынести к менеджеру как самостоятельное предложение (потенциальное
  расширение TASK-010 или отдельная задача), поскольку требует решения пользователя
  (изменение поведения деплоя/валидации — вне изначального scope запроса на лог).
  В текущем раунде оставлено открытым корректно.

### Q-DEV-04 (файловый лог движка) — **значимость: низкая**
- Чисто эксплуатационное удобство (персистентный лог против консоли). Не влияет на
  корректность/наблюдаемость прохождения шагов. Рекомендация — **вариант B**
  (`logging.file.name`) — простой, низкорисковый, но не обязателен; достаточно консоли +
  `docker logs <engine>`. Решение за пользователем/менеджером.

---

## Вывод

Доработка round-02 (`DELIVERY_REWORK`) корректна и полностью отвечает запросу
«усиленный лог прохождения шагов»: INFO-события node/process-уровня и деплоя/запуска,
DEBUG-детализация (шаги BPMN, CloudEvent, делегаты, task-уровень), env-переключаемый
уровень логов. **Контракт события и логика публикации не изменены** (не-регресс),
NFR-04 (без PII) соблюдён, зоны записи соблюдены, unit-тесты зелёные (73 движок,
81 модель). Критические расхождения отсутствуют.

Доработка **не устраняет** первопричину «остановки», а предоставляет диагностическую
видимость — что и было запрошено; корневой сценарий подлежит подтверждению по логу
пользователя, а при необходимости — отдельному решению (Q-DEV-03, рекомендация —
вариант C).

**Вердикт: APPROVED.**

Рекомендации менеджеру: 1) к финальной сдаче согласовать с пользователем уровень логов
по умолчанию (рекомендую `INFO`, DEBUG — только при диагностике); 2) рассмотреть Q-DEV-03
(вариант C — ранняя валидация на деплое) как отдельное решение/задачу; 3) подтверждение
полной сборки `./mvnw -B verify` (T-07/T-08) — на шаге TESTING.

---

# Ревизия round-01 (реализация DEVELOPMENT round-01)
_Первичное ревью; вердикт APPROVED. Сохраняется как история — прошлые раунды не перезаписываются._

- Вердикт: **APPROVED**.
- Реализация T-01..T-06 соответствует `design.md`, ADR-011, ADR-012 (вариант B, DEC-006),
  DEC-002/003/004/005; обратная совместимость (7-/6-арг конструкторы, 6-арг overload)
  сохранена. Поле `taskName` добавлено в контракт события обеих зон, заполняется в
  node-level служителе (fallback на `taskDefinitionKey`), в process-model извлекается
  в потребителе и применяется как текст состояния **только** для node-level `STARTED`.
- Замечания (не блокирующие): полный `verify` с IT отложен на TESTING (T-07/T-08);
  селективная обрезка длины `truncateState` (только ветка `taskName`) соответствует
  design риск 3; проверка сериализации `taskName` в CloudEvent `data` на уровне Kafka —
  на шаге TESTING.
