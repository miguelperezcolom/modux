/**
 * What the model's types and fields are called on the screen. Their names come from the schema, in
 * English; here, the ones a person meets, in Spanish. What is not here keeps the name of its YAML field.
 */
import { language } from './index.js';

const TYPES_ES: Record<string, string> = {
  Aggregate: 'Agregado', 'Ai agent': 'Agente IA', Api: 'API', 'Application event': 'Evento de aplicación', 'Archimate element': 'Elemento ArchiMate',
  'Archimate relation': 'Relación ArchiMate', Area: 'Grupo', 'Bdd scenario': 'Escenario BDD', 'Bounded context': 'Contexto', 'Business rule': 'Regla de negocio',
  'Button group': 'Grupo de botones', 'Code table': 'Tabla de códigos', Component: 'Componente', 'Content store': 'Almacén de contenidos', 'Content type': 'Tipo de contenido',
  'Context map relation': 'Relación entre contextos', 'Custom code': 'Código propio', Decision: 'Decisión', Deployment: 'Despliegue', Diagram: 'Diagrama', Document: 'Documento',
  Domain: 'Dominio DNS', 'Domain event': 'Evento', 'Domain service': 'Servicio de dominio', Entity: 'Entidad', Enum: 'Enumerado', 'Etl flow': 'Flujo ETL',
  'Event aggregation': 'Agregación de eventos', 'External system': 'Sistema externo', 'Feature switch': 'Interruptor', Flow: 'Flujo', 'Functional analysis': 'Análisis funcional',
  Gateway: 'Gateway', Hla: 'Diseño (HLA)', 'Identity provider': 'Proveedor de identidad', 'Integration event': 'Evento de integración', Interaction: 'Interacción', Invariant: 'Invariante',
  'Mcp gateway': 'Gateway MCP', 'Model mapping': 'Traducción', Model: 'Modelo', Module: 'Módulo', Note: 'Nota', Notification: 'Notificación', Page: 'Página', Process: 'Proceso',
  Projection: 'Proyección', Project: 'Proyecto', 'Proxy api': 'Proxy API', 'Query service': 'Query service', Rag: 'RAG', 'Read model': 'Read model', Requirement: 'Requisito', Role: 'Actor',
  Saga: 'Saga', 'Scheduled trigger': 'Tarea programada', Service: 'Servicio', Solution: 'Solución', Subscription: 'Suscripción', System: 'Sistema', Transformation: 'Transformación',
  'Ui adapter': 'App UI', 'Ui shell': 'Shell de UI', Ui: 'Interfaz (UI)', Url: 'URL', 'Use case': 'Caso de uso', 'Value object': 'Value object', View: 'Vista',
  'Workflow gateway': 'Bifurcación o unión', Workflow: 'Workflow', Workshop: 'Taller', Story: 'Historia', 'Story sentence': 'Frase',
  // the pieces one adds inside
  'Decision rule': 'Regla', 'Model field': 'Campo', 'Model field validation': 'Validación', 'Model mapping rule': 'Regla de traducción', 'Use case step': 'Paso', 'Use case scenario': 'Escenario', 'Scenario fact': 'Hecho',
  Operation: 'Operación', 'Operation step': 'Paso', 'Api operation': 'Operación API', 'Query operation': 'Consulta', 'Gateway operation': 'Operación', 'Enum value': 'Valor', 'Workflow step': 'Paso',
  'Ui menu item': 'Entrada de menú', 'Page button': 'Botón', 'External system table': 'Tabla externa', 'Lifecycle transition': 'Transición', 'Env var': 'Variable de entorno',
};
/** In English only what the code calls otherwise: the screen has always said «Actor». */
const TYPES_EN: Record<string, string> = { Role: 'Actor', Area: 'Group', Hla: 'HLA', Api: 'API', 'Ui adapter': 'UI app', Ui: 'UI', Url: 'URL', Rag: 'RAG' };

/** A list is called in the plural of its field, which not every word has. */
const FIELDS_EN: Record<string, string> = { Froms: 'From', Tos: 'To', Excepts: 'Except' };
const FIELDS_ES: Record<string, string> = {
  Name: 'Nombre', Description: 'Descripción', Project: 'Proyecto', Type: 'Tipo', Model: 'Modelo', 'Use case': 'Caso de uso', 'Bounded context': 'Contexto', Decisions: 'Decisiones', 'Supersedes decisions': 'Sustituye a', Froms: 'De', Tos: 'A', Excepts: 'Menos', Label: 'Etiqueta',
  Operation: 'Operación', Field: 'Campo', Title: 'Título', Path: 'Ruta', Steps: 'Pasos', Aggregate: 'Agregado', Expression: 'Expresión', 'Output model': 'Modelo de resultado', 'Input model': 'Modelo de entrada',
  Kind: 'Clase', 'Custom code': 'Código propio', Operations: 'Operaciones', 'Domain event': 'Evento', 'Query operation': 'Consulta', Invariants: 'Invariantes', 'Use cases': 'Casos de uso', Value: 'Valor',
  Values: 'Valores', Event: 'Evento', Intent: 'Intención', Condition: 'Condición', Text: 'Texto', Action: 'Acción', Source: 'Origen', Target: 'Destino', Fields: 'Campos', Mode: 'Modo', Status: 'Estado',
  Database: 'Base de datos', Validations: 'Validaciones', Direction: 'Dirección', Version: 'Versión', Priority: 'Prioridad', Groups: 'Grupos', Roles: 'Roles', Required: 'Obligatorio', 'Default value': 'Valor por defecto',
  Collection: 'Lista', Rules: 'Reglas', Message: 'Mensaje', Icon: 'Icono', Page: 'Página', Pages: 'Páginas', Services: 'Servicios', Service: 'Servicio', Modules: 'Módulos', Port: 'Puerto', Urls: 'URLs',
  Requirements: 'Requisitos', Criterion: 'Criterio', Evidence: 'Evidencia', 'Resolved bys': 'Con qué se resuelve', Code: 'Código', Category: 'Categoría', Anonymous: 'Sin inicio de sesión', Scenarios: 'Escenarios',
  'Allowed use cases': 'Casos de uso permitidos', 'Allowed query services': 'Query services permitidos', 'Exposed as ui': 'Con pantalla', 'Exposed as rest': 'Con REST', 'Exposed as mcp': 'Con MCP',
  Given: 'Dado', When: 'Cuando', Then: 'Entonces', Result: 'Resultado', Buttons: 'Botones', 'Menu items': 'Menú', 'Parent system': 'Sistema al que pertenece', 'Package name': 'Paquete', 'Output path': 'Carpeta de salida',
  Objective: 'Objetivo', 'Out of scope': 'Fuera del alcance', Views: 'Vistas', View: 'Vista', Notes: 'Notas', Note: 'Nota', Owner: 'Responsable', 'Value objects': 'Value objects', Entitys: 'Entidades',
  Aggregates: 'Agregados', 'Domain events': 'Eventos', 'Read models': 'Read models', Subscriptions: 'Suscripciones', 'Subdomain type': 'Tipo de subdominio', Main: 'Principal', Elements: 'Elementos', Lifecycle: 'Ciclo de vida',
};

export const typeName = (english: string): string => (language() === 'es' ? TYPES_ES : TYPES_EN)[english] ?? english;
export const fieldName = (english: string): string => (language() === 'es' ? FIELDS_ES : FIELDS_EN)[english] ?? english;
