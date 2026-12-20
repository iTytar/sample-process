/**
 * Декларация типа для пакета `camunda-bpmn-js-behaviors` (TASK-011, T-01/T-02,
 * ADR-001).
 *
 * `camunda-bpmn-js-behaviors@1.0.0` (bpmn.io) не поставляет собственных `.d.ts`.
 * В составе npm-пакета нет корневой точки входа `lib/index.js` (показана
 * `main`, но файл отсутствует в тарабале; подтверждено T-01) — импортируется
 * документированный в README пакета субпуть `lib/camunda-platform` (default
 * export — diagram-js модуль behaviors Camunda Platform 7: conditional flows,
 * copy-paste, user-task forms и т.п.).
 *
 * Типизация сознательно упрощена до `any` (стиль `bpmn-moddle.d.ts`).
 */
declare module 'camunda-bpmn-js-behaviors/lib/camunda-platform' {
  const camundaPlatformBehaviors: any;
  export default camundaPlatformBehaviors;
}
