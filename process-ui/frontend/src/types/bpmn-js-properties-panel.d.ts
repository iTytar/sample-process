/**
 * Декларация типов для пакета `bpmn-js-properties-panel` (TASK-011, T-01/Т-02,
 * ADR-001).
 *
 * `bpmn-js-properties-panel@5.0.0` (bpmn.io) не поставляет собственных `.d.ts`.
 * Пакет подключается как внутренний модуль bpmn-js: `BpmnPropertiesPanelModule`
 * регистрирует сервис свойств-панели, который сам монтирует панель (класс
 * `PropertiesPanel` из `@bpmn-io/properties-panel`) в контейнер, указанный
 * в конфигурации моделлера `propertiesPanel: { parent: HTMLElement }`
 * (гейт T-01, экспорт пакета — `dist/index.esm.js` / README).
 *
 * Типизация сознательно упрощена до `any` (стиль `bpmn-moddle.d.ts`): состав
 * модулей (diagram-js module definition) не требует строгой типизации в коде
 * приложения; `strict` соблюдён.
 */
declare module 'bpmn-js-properties-panel' {
  /** Модуль bpmn-js: сервис `propertiesPanel` (рендер панели, attach/detach). */
  export const BpmnPropertiesPanelModule: any;
  /** Модуль-провайдер стандартных BPMN-свойств (id, name, documentation, …). */
  export const BpmnPropertiesProviderModule: any;
  /** Модуль-провайдер Camunda Platform 7: `camunda:`-атрибуты задач
   *  (serviceTask: class/delegateExpression/type/expression/connector;
   *  userTask: assignee/candidateUsers/candidateGroups/formKey). */
  export const CamundaPlatformPropertiesProviderModule: any;
}

// CSS панели (актив-файл `@bpmn-io/properties-panel`; путь подтверждён T-01).
declare module '@bpmn-io/properties-panel/assets/properties-panel.css';
