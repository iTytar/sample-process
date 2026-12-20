# Self-check — TASK-010, 02-development, round-05

## Команды и результат

```bash
./mvnw -B -pl process-engine -am test
```

- **Результат: BUILD SUCCESS** (Reactor: `process-parent`, `process-engine`).
- **Tests run: 95**, Failures 0, Errors 0, Skipped 0 (было **90** → **+5** новых
  unit-теста защиты от дублирования).
- Ключевые модули: `GlobalActivityNodeEventPublishingBpmnParseListenerTest` — 20
  (было 15, +5), `ProcessEngineConfigTest` — 2, `ProcessServiceTest` — 26,
  `EngineApplicationTests` — 1 (контекст стартовал, движок построен, очищенный
  `sample-process.bpmn` задеплоен без ручных node-listener'ов).

## Первопричина дубликата (почему старая защита не сработала)

Ручной `camunda:executionListener delegateExpression="${taskEventPublishingListener}"`
во внешне задеплоенной `user-v5-process.bpmn` на узле `sampleTask` («шаг 2»)
парсится Camunda 7.24.0 в экземпляр
`org.camunda.bpm.engine.impl.bpmn.listener.DelegateExpressionExecutionListener`
(для `expression` — в `ExpressionExecutionListener`), который **оборачивает
выражение** (`${taskEventPublishingListener}`) и резолвит бин в рантайме.

Текущая защита:
```java
List<ExecutionListener> existing = activity.getExecutionListeners(eventName);
if (existing == null || !existing.contains(taskEventPublishingListener)) {
    activity.addExecutionListener(eventName, taskEventPublishingListener);
}
```
`List.contains(taskEventPublishingListener)` сравнивает по `equals()`/идентичности.
`DelegateExpressionExecutionListener` **не переопределяет `equals()`** (подтверждено
`javap -p` по `camunda-engine-7.24.0.jar`), поэтому сравнение идёт по тождеству
объектов. Слушатель из BPMN — **другой объект**, чем Spring-бин
`taskEventPublishingListener`, инжектируемый в parse-listener. → `contains` =
`false` → глобальный parse-listener добавляет свой слушатель → узел публикует
`STARTED`/`COMPLETED` **дважды** (глобальный + ручной).

Это ровно сценарий риска №6 ADR-013 / DEC-013, зафиксированный devops
(`diagnostics.md` §«Побочная находка»): на «шаг 2» в engine-логе дубли
(468/470, 633/635, 650/655), в модели — `seq=5`/`seq=7`.

## Как устранено (механика проверки)

В `addNodeExecutionListenerIfAbsent` вместо `contains(bean)` вызывается
`hasTaskEventPublishingListener(existing)`, который возвращает `true`, если среди
уже присутствующих node-listener'ов есть:

1. **сам инжектируемый бин** по тождеству (`listener == taskEventPublishingListener`) —
   прежний сценарий (когда бин уже добавлен на `start`/`end`), и
2. **Camunda-обёртка**, чей delegate-выражение ссылается на тот же Spring-бин
   `taskEventPublishingListener` (`DelegateExpressionExecutionListener` /
   `ExpressionExecutionListener`; текст выражения `getExpressionText()`),
   независимо от формы записи: `${taskEventPublishingListener}`,
   `#{taskEventPublishingListener}`, либо голое `taskEventPublishingListener`
   (нормализация в `stripExpressionBody`).

Если такой слушатель уже есть → повторное добавление **пропускается**. Если у узла
**нет** ручного публикующего слушателя (в т.ч. репо-модель `sample-process.bpmn`,
где ручные node-listener'ы вычищены в T-15) — глобальный слушатель добавляется
**ровно один раз**. Посторонний ручной слушатель (другой бин, напр.
`${someOtherListener}`) **не блокирует** автопростановку публикатора — иначе узел
остался бы без node-событий.

## Покрытие unit-тестами

| Сценарий | Тест | Ожидание |
|---|---|---|
| Ручной `delegateExpression=${taskEventPublishingListener}` на узле | `manualDelegateExpressionListener_forTaskEventPublishing_isNotDuplicated` | START/END не дублируются (addExecutionListener не вызван) |
| Ручной `expression=${taskEventPublishingListener}` | `manualExpressionListener_forTaskEventPublishing_isNotDuplicated` | START не дублируется; END — добавляется (там ручного нет) |
| Посторонний ручной слушатель (другой бин) | `manualDelegateExpressionListener_forOtherBean_stillAddsPublisher` | публикатор всё равно добавляется (не-регресс) |
| `#{taskEventPublishingListener}` | `..._hashVariant_isNotDuplicated` | не дублируется |
| голое `taskEventPublishingListener` | `..._bareBeanName_isNotDuplicated` | не дублируется |
| Ручной отсутствует (репо-модель T-15) | существующие `parse*Task_addsStartAndEnd` | публикатор добавляется ровно один раз |

## Не-регресс

- `sample-process.bpmn` (T-15) не изменён: ручные node-listener'ы вычищены, узлы
  получают глобальный публикатор однократно; process-уровневый
  `processCompletionListener` сохранён.
- Контракт события `taskName`, task-/process-уровень, корреляция, дедупликация —
  не затронуты (изменён только parse-listener-helper).
- Зоны записи соблюдены: только `process-engine/src/main/**` +
  `config/`-unit-тест + артефакты round-05. `process-model`, `process-gateway`,
  `process-ui`, `pom.xml`, `src/test/resources/it/**` — не изменены.

## Известные ограничения

- **Сквозная проверка «ровно один раз»** (фактический приход `STARTED`/
  `COMPLETED` на «шаг 2» для внешне задеплоенной модели с ручным списоком) —
  зона TESTING (IT), требует передеплоя модели и Kafka/Postgres стенда. На
  unit-уровне подтверждена детекция ручного слушателя и отсутствие повторного
  добавления. Для итогового подтверждения на IT настоятельно рекомендуется
  передеплой `user-v5-process.bpmn` (или модель без ручного node-listener) и
  проверка, что для `sampleTask` приходит ровно один `STARTED`/`COMPLETED`.
- Отсутствие дубликата после фикса зависит от того, что ручной
  `DelegateExpressionExecutionListener` уже присутствует в
  `activity.getExecutionListeners(eventName)` в момент вызова глобального
  parse-listener (это ожидаемо по Camunda-парсингу и подтверждено наблюдаемым
  дублем, т.е. ручной слушатель доступен при проверке).
