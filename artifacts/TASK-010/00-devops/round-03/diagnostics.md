# diagnostics.md — TASK-010, 00-devops, round-03

> Ключевой вопрос: **почему не приходят события о дальнейших шагах (шаг 2/3)?**
> Ответ по факту из логов + БД: события шага 2 И шага 3 **приходят и применяются**. Процесс дошёл
> до шага 3 (userTask) и **ждёт**, т.к. шаг 3 — wait-state. Это **не дефект** (см. диагноз ниже).

---

## 1. Фактическая цепочка «Шаг процесса» (движок) — до какого узла дошёл

Источник: `./.data/logs/process-engine.log` (файловый лог движка, том `./.data/logs`).

Для последнего запуска `processInstanceId=2109` (START 2026-12-06 14:01:52.960):

| Узел | key | name | События |
|---|---|---|---|
| setTaskStatus | `setTaskStatus` | **шаг 1** | STARTED (644) → COMPLETED (646) |
| sampleTask | `sampleTask` | **шаг 2** | STARTED (648) **и STARTED (650)** → COMPLETED (653) **и COMPLETED (655)** |
| userTask | `Activity_1qy7frd` | **шаг 3** | STARTED (657) |

Релевантные строки engine-лога (инстанс 2109):

```
14:01:52.960 INFO TaskEventPublishingListener : Шаг процесса [STARTED]:    key=setTaskStatus, name=шаг 1, processInstanceId=2109, businessKey=64b0666b-...
14:01:52.961 INFO ... : Шаг процесса [COMPLETED]:  key=setTaskStatus, name=шаг 1, ... status=На согласовании
14:01:52.962 INFO ... : Шаг процесса [STARTED]:    key=sampleTask,    name=шаг 2, processInstanceId=2109, ...
14:01:52.963 INFO ... : Шаг процесса [STARTED]:    key=sampleTask,    name=шаг 2, processInstanceId=2109, ...   <-- ДУБЛЬ
14:01:52.963 INFO ... : Шаг процесса [COMPLETED]:  key=sampleTask,    name=шаг 2, ... status=На согласовании
14:01:52.964 INFO ... : Шаг процесса [COMPLETED]:  key=sampleTask,    name=шаг 2, ... status=На согласовании   <-- ДУБЛЬ
14:01:52.964 INFO ... : Шаг процесса [STARTED]:    key=Activity_1qy7frd, name=шаг 3, processInstanceId=2109, ...
```

- **Процесс дошёл до шага 3.** `STARTED` «шаг 3» опубликован. `COMPLETED` «шаг 3» **нет** — потому что
  шаг 3 — **userTask (wait-state)**, и он ожидает завершения задачи человеком.
- `PROCESS_COMPLETED` **не публиковался** ни для одного инстанса (grep по `PROCESS_COMPLETED`/комплет-
  лисенеру — пусто): ни один процесс не дошёл до `endEvent`.

## 2. Что показала модель (Применено событие движка / Применение события)

Источник: `./.data/logs/process-model.log` (`TaskEventConsumer`, `TaskEventService`), инстанс 2109.
`taskName` присутствует в INFO-строке «Применено событие движка» (developer round-04 — реализовано).

```
14:01:52.987 INFO TaskEventConsumer : Применено событие движка: taskId=64b0666b-..., eventType=STARTED,   eventId=..., taskName=шаг 1, taskStatus=null,     taskDefinitionKey=setTaskStatus,     seq=2
14:01:53.001 INFO ... : Применено событие движка: ... eventType=COMPLETED ... taskName=шаг 1, taskStatus=На согласовании, taskDefinitionKey=setTaskStatus,     seq=3   state='шаг 1'→'НЕ ОПРЕДЕЛЕНО'
14:01:53.008 INFO ... : Применено событие движка: ... eventType=STARTED   ... taskName=шаг 2, taskStatus=На согласовании, taskDefinitionKey=sampleTask,        seq=4   state='НЕ ОПРЕДЕЛЕНО'→'шаг 2'
14:01:53.016 INFO ... : Применено событие движка: ... eventType=STARTED   ... taskName=шаг 2, ... seq=5  (ДУБЛЬ, state='шаг 2'→'шаг 2')
14:01:53.022 INFO ... : Применено событие движка: ... eventType=COMPLETED ... taskName=шаг 2, ... seq=6   state='шаг 2'→'НЕ ОПРЕДЕЛЕНО'
14:01:53.030 INFO ... : Применено событие движка: ... eventType=COMPLETED ... taskName=шаг 2, ... seq=7  (ДУБЛЬ, state='НЕ ОПРЕДЕЛЕНО'→'НЕ ОПРЕДЕЛЕНО')
14:01:53.036 INFO ... : Применено событие движка: ... eventType=STARTED   ... taskName=шаг 3, taskStatus=На согласовании, taskDefinitionKey=Activity_1qy7frd, seq=8   state='НЕ ОПРЕДЕЛЕНО'→'шаг 3'
```

- **Последнее применённое событие — `STARTED` «шаг 3» (`seq=8`)**, текст состояния задачи → **«шаг 3»**.
- Никакой ошибки/rollback в модели — события применяются последовательно, `seq` монотонно растёт.

## 3. Данные БД (разобранный движок, `jdbc:h2:file:./.data/h2/engine`)

Запрос через H2 Shell (read-only, `ACCESS_MODE_DATA=r`). Данные подтверждают: **процесс стоит на
wait-state userTask «Шаг 3», инцидентов нет.**

**ACT_RU_TASK** (активные задачи):
```
ID_  | PROC_INST_ID_ | NAME_ | TASK_DEF_KEY_     | ASSIGNEE_ | CREATE_TIME_
2014 | 2007          | шаг 3 | Activity_1qy7frd  | null      | 2026-12-06 13:59:48
2108 | 2101          | шаг 3 | Activity_1qy7frd  | null      | 2026-12-06 14:01:49
2116 | 2109          | шаг 3 | Activity_1qy7frd  | null      | 2026-12-06 14:01:52
```
→ Единственная активная задача каждого запуска — **«шаг 3»**, без исполнителя (assignee=NULL),
создана в момент `STARTED` шаг 3.

**ACT_HI_PROCINST** (история инстансов):
```
PROC_INST_ID_ | PROC_DEF_KEY_ | BUSINESS_KEY... | START_TIME_              | END_TIME_ | DELETE_REASON_
2109 | sampleProcess | 64b0666b-... | 2026-12-06 14:01:52.96 | null | -
2101 | sampleProcess | 242996c7-... | 2026-12-06 14:01:48.96 | null | -
2007 | sampleProcess | 02617e2f-... | 2026-12-06 13:59:47.89 | null | -
```
→ `END_TIME_` = **NULL** и `DELETE_REASON_` = `-` → инстансы **RUNNING** (не завершены), процесс
**не докатился до `endEvent`**, стоит на ожидании.

**ACT_HI_INCIDENT** / **ACT_RU_INCIDENT**:
```
ACT_HI_INCIDENT COUNT = 0      → инцидентов (ошибок делегата/движка) НЕТ
ACT_RU_INCIDENT  — пусто
```

**ACT_RU_EXECUTION** (инстанс 2109):
```
ID_ | PROC_INST_ID_ | ACT_ID_           | SUSPENSION_STATE_
2109 | 2109         | Activity_1qy7frd  | 1
```
→ активная исполняемая ветка находится **на узле `Activity_1qy7frd` (шаг 3)**; `SUSPENSION_STATE_=1`
(активна, не suspended).

**ACT_RE_PROCDEF / ACT_RE_DEPLOYMENT** — какую модель фактически исполняет движок:
```
ACTIVE def = sampleProcess:7:2006  ← deployment 2004 = "user-v5-process" (2026-12-06 13:59:45)
  (более свежий, чем bpmn/sample-process.bpmn:6:2003 из deployment 2001)
```
→ Работающая модель — **`user-v5-process.bpmn`** (внешне задеплоенный пользователем через API,
в репозитории его **нет**). Это 3-шаговая модель с userTask «Шаг 3».

## 4. Точный диагноз — почему «нет событий шагов 2/3»

**Ответ: события шагов 2 и 3 ПРИХОДЯТ.** Диагноз классифицируем как **(а) wait-state на userTask**
(остановка процесса на ожидании задачи пользователя), а **не** (б)/(в)/(г)/(д).

| Гипотеза из задания | Подтверждено? | Обоснование |
|---|---|---|
| **(а) wait-state на userTask** | **ДА — первопричина** | «Шаг 3» — userTask (`Activity_1qy7frd`). Он по определению ждёт завершения человеком. `COMPLETED`/`PROCESS_COMPLETED` не будет, пока задачу не закроют. В ACT_RU_TASK — активный «шаг 3», инстанс RUNNING. |
| (б) ошибка делегата | нет | `ACT_HI_INCIDENT` = 0; делегаты `setTaskStatus`/`sampleAutoComplete` отработали (`SampleAutoCompleteDelegate`, `SetTaskStatusDelegate`). |
| (в) разрыв потока / неверное соединение узлов | нет | Поток дошёл до шага 3 (`ACT_RU_EXECUTION` на `Activity_1qy7frd`); связки шаг1→шаг2→шаг3 отработали. |
| **(г) не-применение глобальной публикации** | **НЕТ — глобальный parse-listener работает** | Node-события приходят **для всех узлов**, в т.ч. для userTask «Шаг 3» (STARTED «шаг 3»). Событие `STARTED` «Шаг 3» с именем пришло и применено (цель TASK-010 достигнута). |
| (д) rollback из-за недополуч. делегата | нет | Инстанс создан и исполняется (не откачен); нет инцидента, нет `END_TIME_` с ошибкой. |

**Строки-доказательства (модель, инстанс 2109):**
```
INFO ... TaskEventConsumer : Применено событие движка: ... eventType=STARTED ... taskName=шаг 3 ... seq=8
DEBUG ... TaskEventService : Применено событие: ... taskName=шаг 3, state='НЕ ОПРЕДЕЛЕНО'→'шаг 3'
```
**Строка-доказательство (движок):**
```
INFO ... TaskEventPublishingListener : Шаг процесса [STARTED]: key=Activity_1qy7frd, name=шаг 3, processInstanceId=2109, ...
```

## 5. Побочная находка (риск, к developer/architect, НЕ инфраструктура)

**Двойная публикация node-событий для `sampleTask` (шаг 2)** — на каждый инстанс `STARTED`/`COMPLETED`
по `sampleTask` приходят **дважды**: в engine-логе дубли (468/470, 633/635, 650/655 и т.д.), в модели —
дубли на `seq=5` и `seq=7`. При этом `setTaskStatus` (шаг 1) публикуется **однократно**.

Это признак того, что в **внешне задеплоенной** модели `user-v5-process.bpmn` на узле `sampleTask`
**всё ещё присутствует ручной `camunda:executionListener`** (`${taskEventPublishingListener}`), а
глобальный `GlobalActivityNodeEventPublishingBpmnParseListener` (ADR-013) добавляет свой → дубль на
`START`/`END`. Для `setTaskStatus` ручного слушателя нет → только глобальный (однократно). Это ровно
тот сценарий **риска №6 ADR-013 / DEC-013** («вычистка ручных node-listener'ов из BPMN») — но он
относится не к инфраструктуре, а к **содержимому задеплоенного BPMN** (зона developer/architect).

Не является причиной отсутствия шага 3. Дубли не ломают корреляцию/дедупликацию (`source_event_id`
различны), но создают лишние записи `state` (напр. «шаг 2»→«шаг 2», «НЕ ОПРЕДЕЛЕНО»→«НЕ ОПРЕДЕЛЕНО»).

## 6. Практическая цель — как увидеть «события шагов 2/3» (что сделать)

- **События шагов 2 и 3 УЖЕ видны** (STARTED с `taskName` «шаг 2» / «шаг 3») — цель TASK-010
  (имя шага на node-level STARTED) по факту **достигнута**.
- Если требуется **завершить процесс** (`COMPLETED` «шаг 3» + `PROCESS_COMPLETED` → «ЗАВЕРШЕНО»),
  то для задеплоенной модели с userTask «Шаг 3» нужно **выполнить (complete) задачу «Шаг 3»**
  (назначить исполнителя/закрыть задачу через API/UI). Это **пользовательское действие**, не дефект.
- Если нужна **авто-завершаемая демо-цепочка** (до `PROCESS_COMPLETED` без ручного шага) — **передеплой
  актуальной** `process-engine/src/main/resources/bpmn/sample-process.bpmn` (2-шаговая модель с
  `serviceTask`, без userTask «Шаг 3»; в репо уже вычищены ручные node-listener'ы). После передеплоя
  будет публиковаться `PROCESS_COMPLETED`. Т.е. **решение — передеплой нужной модели**, а не правка
  инфраструктуры.
- Для устранения **дублей** на «шаг 2» — вычистить ручной `camunda:executionListener` из узла
  `sampleTask` в задеплоенной модели (или задеплоить модель из репо без ручного слушателя) — **зона
  developer/architect**.

## 7. Сводка для менеджера

- Процесс дошёл до **шага 3** (userTask), `STARTED` «шаг 3» пришёл и применён (`state='шаг 3'`).
- Остановка — **(а) wait-state на userTask** «Шаг 3»: нет `COMPLETED`/`PROCESS_COMPLETED` до завершения
  задачи человеком. **Дефекта (б/в/г/д) нет.**
- Данные БД подтверждают: один активный task «шаг 3», инстанс RUNNING, инцидентов 0.
- Побочно: **двойная публикация** node-событий на `sampleTask` — следствие ручного
  `camunda:executionListener`, оставшегося во внешне задеплоенной `user-v5-process.bpmn`
  (риск №6 ADR-013); зона developer/architect.
- Рекомендация devops: **передеплой актуальной** `sample-process.bpmn` (или вычистить ручной
  слушатель) — тогда будет чистая цепочка и `PROCESS_COMPLETED`; при сохранении userTask — шаг 3
  остаётся wait-state по своей природе.
