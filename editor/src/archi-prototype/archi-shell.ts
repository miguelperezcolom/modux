/**
 * Archi-style shell (PROTOTYPE) — four-zone Archi layout over the real
 * `modux-canvas`, with Archi's drawing UX handled INSIDE the canvas (tool mode):
 * pick a tool, click-to-place nodes, click-source→click-target with live rubber
 * line + green/red target feedback, magic connector, create-on-empty, and Archi's
 * validity rule from Archi's real matrix. The shell only owns semantics (validity,
 * menus, model mutation); the canvas owns the gesture + feedback (direct manipulation).
 */
import { LitElement, html, css, nothing, svg, type TemplateResult, type PropertyValues } from 'lit';
import { customElement, state, property } from 'lit/decorators.js';
import '../modux-canvas.js';
import { accessEditor } from './access-editor.js';
import { SYMBOLS, type CanvasTool, type ModuxCanvas } from '../modux-canvas.js';
import type { Scene, SceneNode, SceneEdge, Point } from '../scene.js';
import './diagram-review.js';
import type { DiagramReview } from './diagram-review.js';
import { viewImage } from '../view-image.js';
import { holders, viewPage } from '../view-page/view-page.js';
import type { AggregateRef, ModuxModel } from '../model.js';
import './deployment-panel.js';
import './agent-review-panel.js';
import './all-fields.js';
import './walkthrough-panel.js';
import './workflow-trace-panel.js';
import { onDrawing, tours, useCaseWalk, walkthrough } from './walkthrough.js';
import { fieldLabel, typeLabel } from './all-fields.js';
import { analysisPanel, hlaPanel } from './requirements-panel.js';
import { rawType } from './all-fields.js';
import { toolAbout } from './tool-about.js';
import { effectOf, type Effect } from './connect-effect.js';
import { HOLDERS, besideOthers, growDown, heldBy, landing, makeRoom, onlyDrawnIn, spotInside, type Dropped, type Landing, type Where } from './placement.js';
import { LEVELS, levelBoxes, levelViewId, nextPieces, outerViews, pathOf, subjectOf, viewsOf } from './levels.js';
import type { ViewDocument } from '../host/ide-fs.js';
import { ROOT_TYPES, everything, locate, rootDef, type Located } from '../store/schema.js';
import { hasState, hasSunset, idsIn, ownState, type ElementState } from '../store/element-state.js';
import type { ModelStore } from '../store/store.js';
import { generatesNothing } from './not-generated.js';
import './impact-panel.js';
import { whereUsed, type Use } from '../store/where-used.js';
import { freeFormRoutes } from '../edge-routing.js';
import { autoLayout } from '../autolayout.js';
import { diagramChoices, isInfrastructure, savedKinds, viewpointPreference, viewpoints } from './system-diagram.js';
import { catalogSearch, searchPage, SEARCH_PAGE, type CatalogRow } from './catalog-search.js';
import { catalogEntries, holdsSteps, retypeKey, type CatalogEntry } from './catalog.js';
import { detailRows, freeInColumn, openBox, relatedTo, resizeFromCorner, viewEdges } from './view-edges.js';
import { RETYPES, retypeTargets } from '../store/commands/retype.js';
import { snapValue } from '../snap.js';

/** SPIKE: a free-form view is just which model elements it shows and where. */
type ViewMembers = { members: { id: string; x: number; y: number; w: number; h: number; fill?: string; /** Shows its detail (fields, menu, steps). */ open?: boolean }[] };
import { EXAMPLE_SCENE, LAYER, ARCHIMATE_SYMBOL, layerName, type LayerKey } from './example-scene.js';
import { validRelations, canDraw, REL_NOTATION, REL_TYPES, relLabel, type RelOption } from './magic.js';
import { connectionOptions, type GestureHost } from '../gestures.js';
import type { ModuxCommand } from '../commands.js';
import { fieldsPanel, invariantPanel, mappingPanel, resultMapping, scenariosPanel, specificProps, type PropsHost } from './element-props.js';
import { viewConnections } from './view-connect.js';
import { lineRemoval } from './view-lines.js';
import { LanguageController, language, t, type MessageKey } from '../i18n/index.js';
import { ARCHIMATE_CONCEPTS, COMMON_CONCEPTS, archimateConcept, archimateKind, conceptLabel, conceptOfKind } from './archimate-concepts.js';

/** A meaning the traced line can take in the model (from the editor's gesture vocabulary). */
interface ConnectOption { id: string; label: string; hint: string; apply(): void; effect?: Effect }

/**
 * A palette tool. A freshly minted model element is named after `toolLabel()`, in the UI language;
 * `defaultName` (Spanish, the original label) is only the fallback for a kind without a message key.
 */
interface ElementTool { kind: string; defaultName: string; layer: LayerKey; w: number; h: number; container?: boolean; group: PaletteGroup; }
/** Element palette groups, in display order — new (high-level) groups slot in here. */
const ELEMENT_GROUPS = ['strategic', 'domain', 'behavior', 'orchestration', 'integration', 'external', 'ai', 'ui', 'deployment', 'modules', 'other',
  'am-business', 'am-application', 'am-technology', 'am-physical', 'am-motivation', 'am-strategy', 'am-implementation', 'am-other'] as const;
const BUILD_GROUPS = ELEMENT_GROUPS.filter((g) => !g.startsWith('am-'));
const DOCUMENT_GROUPS = ELEMENT_GROUPS.filter((g) => g.startsWith('am-'));
type PaletteGroup = (typeof ELEMENT_GROUPS)[number] | 'extras';
const PALETTE_GROUP_KEY: Record<PaletteGroup, MessageKey> = {
  strategic: 'archi.group.strategic', domain: 'archi.group.domain', behavior: 'archi.group.behavior',
  orchestration: 'archi.group.orchestration', integration: 'archi.group.integration', external: 'archi.group.external',
  ai: 'archi.group.ai', ui: 'archi.group.ui', deployment: 'archi.group.deployment', modules: 'archi.group.modules',
  other: 'archi.group.other', extras: 'archi.group.extras',
  'am-business': 'archi.group.am.business', 'am-application': 'archi.group.am.application',
  'am-technology': 'archi.group.am.technology', 'am-physical': 'archi.group.am.physical',
  'am-motivation': 'archi.group.am.motivation', 'am-strategy': 'archi.group.am.strategy',
  'am-implementation': 'archi.group.am.implementation', 'am-other': 'archi.group.am.other',
};
/**
 * Like Archi: every element is dropped at the same default size — its shape and icon say what it is.
 * Only containers (contexts, apps, deployments, groups…) start bigger, to have room for what they hold.
 */
const ARCHI_W = 120;
const ARCHI_H = 55;
/** What is listed inside a box: one line of text. */
const PIECE_H = 26;
const ELEMENT_TOOLS: ElementTool[] = [
  { kind: 'system', defaultName: 'Sistema', layer: 'context', w: 280, h: 170, container: true, group: 'strategic' },
  { kind: 'component', defaultName: 'Contexto', layer: 'context', w: 240, h: 130, container: true, group: 'strategic' },
  { kind: 'aggregate', defaultName: 'Agregado', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'entity', defaultName: 'Entidad', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'value-object', defaultName: 'Value object', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'invariant', defaultName: 'Invariante', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'operation', defaultName: 'Operación', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'operation-step', defaultName: 'Paso de operación', layer: 'behavior', w: ARCHI_W, h: PIECE_H, group: 'domain' },
  { kind: 'enum', defaultName: 'Enumerado', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'read-model', defaultName: 'Read model', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'model', defaultName: 'Modelo', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'code-table', defaultName: 'Tabla de códigos', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'model-field', defaultName: 'Campo', layer: 'domain', w: ARCHI_W, h: PIECE_H, group: 'domain' },
  { kind: 'model-mapping', defaultName: 'Traducción', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'feature-switch', defaultName: 'Interruptor', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'document', defaultName: 'Documento', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'content-type', defaultName: 'Tipo de contenido', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'policy', defaultName: 'Policy', layer: 'domain', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'event', defaultName: 'Evento', layer: 'event', w: ARCHI_W, h: ARCHI_H, group: 'domain' },
  { kind: 'usecase', defaultName: 'Caso de uso', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'use-case-step', defaultName: 'Paso de caso de uso', layer: 'behavior', w: ARCHI_W, h: PIECE_H, group: 'behavior' },
  { kind: 'query-service', defaultName: 'Query service', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'query-operation', defaultName: 'Consulta', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'transformation', defaultName: 'Transformación', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'custom-code', defaultName: 'Código propio', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'service', defaultName: 'Servicio', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'person', defaultName: 'Actor', layer: 'behavior', w: ARCHI_W, h: ARCHI_H, group: 'behavior' },
  { kind: 'workflow', defaultName: 'Workflow', layer: 'orchestration', w: 240, h: 130, container: true, group: 'orchestration' },
  { kind: 'workflow-step', defaultName: 'Paso', layer: 'orchestration', w: ARCHI_W, h: ARCHI_H, group: 'orchestration' },
  { kind: 'workflow-split', defaultName: 'Bifurcación', layer: 'orchestration', w: ARCHI_W, h: ARCHI_H, group: 'orchestration' },
  { kind: 'workflow-join', defaultName: 'Unión', layer: 'orchestration', w: ARCHI_W, h: ARCHI_H, group: 'orchestration' },
  { kind: 'etl-flow', defaultName: 'Flujo ETL', layer: 'orchestration', w: ARCHI_W, h: ARCHI_H, group: 'orchestration' },
  { kind: 'api', defaultName: 'API', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'api-operation', defaultName: 'Operación API', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'proxy-api', defaultName: 'Proxy API', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'integration-event', defaultName: 'Evento integración', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'subscription', defaultName: 'Suscripción', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'event-aggregation', defaultName: 'Agregación de eventos', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'notification', defaultName: 'Notificación', layer: 'api', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'gateway', defaultName: 'Gateway', layer: 'external', w: ARCHI_W, h: ARCHI_H, group: 'integration' },
  { kind: 'gateway-operation', defaultName: 'Operación de gateway', layer: 'external', w: ARCHI_W, h: PIECE_H, group: 'integration' },
  { kind: 'external-system', defaultName: 'Sistema externo', layer: 'external', w: 220, h: 120, container: true, group: 'external' },
  { kind: 'external-table', defaultName: 'Tabla externa', layer: 'external', w: ARCHI_W, h: ARCHI_H, group: 'external' },
  { kind: 'identity-provider', defaultName: 'IdP', layer: 'external', w: ARCHI_W, h: ARCHI_H, group: 'external' },
  { kind: 'ai-agent', defaultName: 'Agente IA', layer: 'ai', w: ARCHI_W, h: ARCHI_H, group: 'ai' },
  { kind: 'mcp-gateway', defaultName: 'Gateway MCP', layer: 'ai', w: ARCHI_W, h: ARCHI_H, group: 'ai' },
  { kind: 'rag', defaultName: 'RAG', layer: 'ai', w: ARCHI_W, h: ARCHI_H, group: 'ai' },
  { kind: 'ui-shell', defaultName: 'Shell de UI', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'ui', defaultName: 'Interfaz (UI)', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'ui-app', defaultName: 'App UI', layer: 'ui', w: 240, h: 130, container: true, group: 'ui' },
  { kind: 'page', defaultName: 'Página', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'button-group', defaultName: 'Grupo de botones', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'mockup', defaultName: 'Mockup', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'menu-item', defaultName: 'Menú', layer: 'ui', w: ARCHI_W, h: ARCHI_H, group: 'ui' },
  { kind: 'deployment', defaultName: 'Servicio (despliegue)', layer: 'tech', w: 280, h: 170, container: true, group: 'deployment' },
  { kind: 'content-store', defaultName: 'Almacén de contenidos', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'deployment' },
  { kind: 'url', defaultName: 'URL', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'deployment' },
  { kind: 'dns-domain', defaultName: 'Dominio DNS', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'deployment' },
  { kind: 'module', defaultName: 'Módulo', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'bff', defaultName: 'BFF', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'acl', defaultName: 'ACL', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'api-gateway', defaultName: 'API Gateway', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'adapter', defaultName: 'Adaptador', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'saga', defaultName: 'Saga', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'projector', defaultName: 'Projector', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'scheduler', defaultName: 'Scheduler', layer: 'tech', w: ARCHI_W, h: ARCHI_H, group: 'modules' },
  { kind: 'junction', defaultName: 'Junction', layer: 'behavior', w: 16, h: 16, group: 'other' },
];

// The ArchiMate elements modux has no concept for — documentation only (archimateElements).
for (const c of ARCHIMATE_CONCEPTS) {
  ELEMENT_TOOLS.push({ kind: archimateKind(c.concept), defaultName: c.es, layer: `am-${c.layer}` as LayerKey, w: ARCHI_W, h: ARCHI_H, group: `am-${c.layer}` as PaletteGroup });
}

/** Non-ArchiMate extras (Archi's Note/Group section of the palette). */
const EXTRA_TOOLS: ElementTool[] = [
  { kind: 'group', defaultName: 'Grupo', layer: 'context', w: 240, h: 150, container: true, group: 'extras' },
  { kind: 'note', defaultName: 'Nota', layer: 'event', w: ARCHI_W, h: ARCHI_H, group: 'extras' },
];

/** Palette kind → the message key of its palette label. */
const TOOL_LABEL_KEY: Record<string, MessageKey> = {
  component: 'archi.element.context', aggregate: 'archi.element.aggregate', entity: 'archi.element.entity',
  'value-object': 'archi.element.valueObject', invariant: 'archi.element.invariant', operation: 'archi.element.operation', 'query-operation': 'archi.element.queryOperation', enum: 'archi.kind.enum', subscription: 'archi.kind.subscription', 'read-model': 'archi.element.readModel',
  policy: 'archi.element.policy', event: 'archi.element.event', usecase: 'archi.element.useCase',
  service: 'archi.element.service', person: 'archi.element.actor', workflow: 'archi.element.workflow',
  'workflow-step': 'archi.element.workflowStep', 'workflow-split': 'archi.element.workflowSplit', 'workflow-join': 'archi.element.workflowJoin', 'use-case-step': 'archi.element.useCaseStep', 'operation-step': 'archi.element.operationStep', 'model-field': 'archi.element.modelField',
  gateway: 'archi.kind.gateway', 'gateway-operation': 'archi.element.gatewayOperation', 'model-mapping': 'archi.element.modelMapping', 'etl-flow': 'archi.element.etlFlow', api: 'archi.element.api',
  'api-operation': 'archi.element.apiOperation', system: 'archi.kind.system', 'proxy-api': 'archi.element.proxyApi',
  'integration-event': 'archi.element.integrationEvent', 'event-aggregation': 'archi.element.eventAggregation', 'external-system': 'archi.element.externalSystem', 'external-table': 'archi.element.externalTable',
  'identity-provider': 'archi.element.identityProvider', 'ai-agent': 'archi.element.aiAgent',
  'mcp-gateway': 'archi.element.mcpGateway', rag: 'archi.element.rag', 'ui-app': 'archi.element.uiApp',
  page: 'archi.element.page', 'menu-item': 'archi.element.menuItem', deployment: 'archi.element.deployment',
  module: 'archi.element.module', bff: 'archi.element.bff', acl: 'archi.element.acl',
  'api-gateway': 'archi.element.apiGateway', adapter: 'archi.element.adapter', saga: 'archi.element.saga',
  projector: 'archi.element.projector', scheduler: 'archi.element.scheduler', junction: 'archi.element.junction',
  'content-type': 'archi.element.contentType', 'content-store': 'archi.element.contentStore',
  model: 'archi.element.model', 'query-service': 'archi.element.queryService', ui: 'archi.element.ui', 'ui-shell': 'archi.element.uiShell',
  mockup: 'archi.element.mockup', 'button-group': 'archi.element.buttonGroup', 'custom-code': 'archi.element.customCode',
  'code-table': 'archi.element.codeTable', 'feature-switch': 'archi.element.featureSwitch', document: 'archi.element.document', notification: 'archi.element.notification',
  transformation: 'archi.element.transformation', url: 'archi.element.url', 'dns-domain': 'archi.element.domain',
  group: 'archi.element.group', note: 'archi.element.note',
};
/** What the palette (and the hints and menus) call a tool, in the current language. */
function toolLabel(el: ElementTool): string {
  if (conceptOfKind(el.kind)) return conceptLabel(el.kind, language());
  const key = TOOL_LABEL_KEY[el.kind];
  return key ? t(key) : el.defaultName;
}

const KIND_LAYER: Record<string, LayerKey> = {
  component: 'context', area: 'context', system: 'context',
  event: 'event',
  operation: 'behavior', 'query-operation': 'behavior', usecase: 'behavior', person: 'behavior', service: 'behavior', policy: 'behavior', 'query-service': 'behavior',
  workflow: 'orchestration', 'workflow-step': 'orchestration', 'workflow-split': 'orchestration', 'workflow-join': 'orchestration', 'etl-flow': 'orchestration', process: 'orchestration',
  api: 'api', 'api-operation': 'api', 'proxy-api': 'api', 'integration-event': 'api', subscription: 'api', 'event-aggregation': 'api', notification: 'api',
  gateway: 'external', 'gateway-operation': 'external', 'use-case-step': 'behavior', 'operation-step': 'behavior', 'model-field': 'domain', 'model-mapping': 'domain',
  'external-system': 'external', 'external-table': 'external', 'identity-provider': 'external',
  'ai-agent': 'ai', 'mcp-gateway': 'ai', rag: 'ai',
  'ui-app': 'ui', page: 'ui', 'menu-item': 'ui', ui: 'ui', 'ui-shell': 'ui', mockup: 'ui', 'button-group': 'ui',
  transformation: 'behavior', 'custom-code': 'behavior', url: 'tech', 'dns-domain': 'tech',
  database: 'tech', broker: 'tech', topic: 'tech',
  deployment: 'tech', module: 'tech', bff: 'tech', acl: 'tech', 'api-gateway': 'tech', adapter: 'tech', saga: 'tech', projector: 'tech', scheduler: 'tech', 'content-store': 'tech',
};
function kindLayer(kind: string): LayerKey {
  const am = archimateConcept(kind);
  if (am) return `am-${am.layer}` as LayerKey;
  return KIND_LAYER[kind] ?? 'domain';
}

/**
 * Bound-mode wiring (free-form view over a real catalog): palette kind → the real modux command
 * that mints the element. Only kinds that create a STANDALONE element visible in the projection
 * are here; parent-only or unsupported kinds fall through to a "not wired" notice. The module
 * patterns (bff/acl/api-gateway/adapter) are minted as plain modules — «al final, eso serán
 * módulos» — until the schema carries a module pattern.
 */
const BOUND_CREATE: Record<string, (id: string, name: string) => Record<string, unknown>> = {
  system: (id, name) => ({ kind: 'add-system', id, name }),
  component: (id, name) => ({ kind: 'add-boundedContext', id, name, subdomainType: 'GENERIC' }),
  aggregate: (id, name) => ({ kind: 'add-aggregate', id, name }),
  // a domain event: dropped inside a context it joins it (BOUND_CONTEXT_TYPE)
  event: (id, name) => ({ kind: 'add-domain-event', id, name }),
  // a cron that fires a use case: dropped in a context it joins it, a line to a use case aims it
  scheduler: (id, name) => ({ kind: 'add-scheduled-trigger', id, name }),
  entity: (id, name) => ({ kind: 'add-entity', id, name }),
  'value-object': (id, name) => ({ kind: 'add-value-object', id, name }),
  person: (id, name) => ({ kind: 'add-actor', id, name }),
  usecase: (id, name) => ({ kind: 'add-use-case', id, name }),
  policy: (id, name) => ({ kind: 'add-use-case', id, name, policy: true }),
  workflow: (id, name) => ({ kind: 'add-workflow', id, name }),
  'workflow-split': (id, name) => ({ kind: 'add-workflow-gateway', id, name, stepType: 'SPLIT' }),
  'workflow-join': (id, name) => ({ kind: 'add-workflow-gateway', id, name, stepType: 'JOIN' }),
  'etl-flow': (id, name) => ({ kind: 'add-etl-flow', id, name }),
  api: (id, name) => ({ kind: 'add-api', id, name }),
  'proxy-api': (id, name) => ({ kind: 'add-proxy-api', id, name }),
  'external-system': (id, name) => ({ kind: 'add-external-system', id, name }),
  'identity-provider': (id, name) => ({ kind: 'add-identity-provider', id, name }),
  'ai-agent': (id, name) => ({ kind: 'add-ai-agent', id, name }),
  'mcp-gateway': (id, name) => ({ kind: 'add-mcp-gateway', id, name }),
  rag: (id, name) => ({ kind: 'add-rag', id, name }),
  'content-type': (id, name) => ({ kind: 'add-content-type', id, name }),
  'content-store': (id, name) => ({ kind: 'add-content-store', id, name }),
  'ui-app': (id, name) => ({ kind: 'create-ui-app', id, name }),
  page: (id, name) => ({ kind: 'create-ui-page', id, name }),
  ui: (id, name) => ({ kind: 'add-ui', id, name }),
  'ui-shell': (id, name) => ({ kind: 'add-ui-shell', id, name }),
  mockup: (id, name) => ({ kind: 'add-mockup', id, name }),
  'button-group': (id, name) => ({ kind: 'add-button-group', id, name }),
  'custom-code': (id, name) => ({ kind: 'add-custom-code', id, name }),
  model: (id, name) => ({ kind: 'add-model', id, name }),
  transformation: (id, name) => ({ kind: 'add-transformation', id, name }),
  'feature-switch': (id, name) => ({ kind: 'add-feature-switch', id, name }),
  'am:Requirement': (id, name) => ({ kind: 'add-element', type: 'requirements', id, name }),
  'code-table': (id, name) => ({ kind: 'add-code-table', id, name }),
  service: (id, name) => ({ kind: 'add-domain-service', id, name }),
  url: (id, name) => ({ kind: 'add-url', id, name }),
  'dns-domain': (id, name) => ({ kind: 'add-domain', id, name }),
  deployment: (id, name) => ({ kind: 'add-service', id, name }),
  module: (id, name) => ({ kind: 'add-module', id, name, boundedContextId: '' }),
  bff: (id, name) => ({ kind: 'add-module', id, name, boundedContextId: '' }),
  acl: (id, name) => ({ kind: 'add-module', id, name, boundedContextId: '' }),
  'api-gateway': (id, name) => ({ kind: 'add-module', id, name, boundedContextId: '' }),
  adapter: (id, name) => ({ kind: 'add-module', id, name, boundedContextId: '' }),
  // to explain, not to build
  note: (id, name) => ({ kind: 'add-note', id, name }),
  group: (id, name) => ({ kind: 'add-area', id, name }),
  // They live inside a parent: dropped on it (BOUND_NEST), or created loose and adopted later by a line.
  invariant: (id, name) => ({ kind: 'add-loose-element', id, name, elementType: 'invariant' }),
  operation: (id, name) => ({ kind: 'add-loose-element', id, name, elementType: 'operation' }),
  gateway: (id, name) => ({ kind: 'add-element', type: 'gateways', id, name }),
  'model-mapping': (id, name) => ({ kind: 'add-element', type: 'modelMappings', id, name }),
  enum: (id, name) => ({ kind: 'add-element', type: 'enums', id, name }),
  projector: (id, name) => ({ kind: 'add-element', type: 'projections', id, name }),
  subscription: (id, name) => ({ kind: 'add-element', type: 'subscriptions', id, name }),
  'event-aggregation': (id, name) => ({ kind: 'add-element', type: 'eventAggregations', id, name }),
  saga: (id, name) => ({ kind: 'add-element', type: 'sagas', id, name }),
  'read-model': (id, name) => ({ kind: 'add-element', type: 'readModels', id, name }),
  'integration-event': (id, name) => ({ kind: 'add-element', type: 'integrationEvents', id, name }),
};

/** Kinds that live inside another element: dropped on its box, they are born there, and drawn below it (or where they fall, `inside` it; or in its list, `stacked`, and it grows). */
const BOUND_NEST: Partial<Record<string, { in: string[]; inside?: boolean; stacked?: boolean; add(id: string, name: string, ownerId: string): Record<string, unknown> }>> = {
  'api-operation': { in: ['api'], add: (id, name, apiId) => ({ kind: 'add-api-operation', apiId, id, name }) },
  invariant: { in: ['aggregate', 'entity', 'value-object'], add: (id, name, ownerId) => ({ kind: 'add-invariant', ownerId, id, name }) },
  'query-operation': { in: ['query-service'], add: (id, name, queryServiceId) => ({ kind: 'add-query-operation', queryServiceId, id, name }) },
  'workflow-step': { in: ['workflow'], inside: true, add: (id, name, workflowId) => ({ kind: 'add-workflow-step', workflowId, id, name }) },
  'model-field': { in: ['model'], stacked: true, add: (id, name, modelId) => ({ kind: 'add-model-field', modelId, fieldId: id, name }) },
  'use-case-step': { in: ['usecase', 'policy'], stacked: true, add: (id, name, useCaseId) => ({ kind: 'add-use-case-step', useCaseId, id, name }) },
  'gateway-operation': { in: ['gateway'], stacked: true, add: (id, name, gatewayId) => ({ kind: 'add-piece', type: 'gateways', id: gatewayId, list: 'operations', piece: { id, name } }) },
  'external-table': { in: ['external-system'], inside: true, add: (id, name, boundedContextId) => ({ kind: 'add-external-table', id, name, boundedContextId }) },
  // on a step that decides or repeats: what is done when it holds, or with each one
  'operation-step': { in: ['operation', 'operation-step'], stacked: true, add: (id, name, ownerId) => ({ kind: 'add-operation-step', ownerId, id, name }) },
  operation: { in: ['aggregate', 'service'], add: (id, name, aggregateId) => ({ kind: 'add-operation', aggregateId, id, name }) },
};

/** Kinds the model has no place for outside a bounded context: they are minted where they are dropped. */
const BOUND_CREATE_IN_CONTEXT: Partial<Record<string, (id: string, name: string, boundedContextId: string) => Record<string, unknown>>> = {
  'query-service': (id, name, boundedContextId) => ({ kind: 'add-query-service', id, name, boundedContextId }),
  document: (id, name, boundedContextId) => ({ kind: 'add-document', id, name, boundedContextId }),
  notification: (id, name, boundedContextId) => ({ kind: 'add-notification', id, name, boundedContextId }),
};

/** Human label of a node kind, for the catalog tree — elements of different kinds often share a name. */
const CATALOG_KIND_LABEL_KEY: Record<string, MessageKey> = {
  ...TOOL_LABEL_KEY,
  deployment: 'archi.kind.deployment', service: 'archi.kind.domainService', 'query-service': 'archi.kind.queryService',
  model: 'archi.kind.model', enum: 'archi.kind.enum', system: 'archi.kind.system', projector: 'archi.kind.projection', saga: 'archi.kind.saga',
  area: 'archi.element.group', gateway: 'archi.kind.gateway', subscription: 'archi.kind.subscription', notification: 'archi.kind.notification',
  process: 'archi.kind.process',
  database: 'archi.diagram.database', topic: 'archi.diagram.topic', broker: 'archi.diagram.broker',
};
function catalogKindLabel(kind: string): string {
  if (conceptOfKind(kind)) return conceptLabel(kind, language());
  const key = CATALOG_KIND_LABEL_KEY[kind];
  return key ? t(key) : kind;
}

/** Palette kind → store type, for a freshly minted element that is not in the projection yet. */
const BOUND_CONTEXT_TYPE: Record<string, string> = {
  aggregate: 'aggregates', usecase: 'useCases', policy: 'useCases', event: 'domainEvents',
  scheduler: 'scheduledTriggers', service: 'domainServices', 'code-table': 'codeTables', 'feature-switch': 'featureSwitches', 'content-type': 'contentTypes',
  ui: 'uis', 'ui-app': 'uiAdapters', 'read-model': 'readModels', 'integration-event': 'integrationEvents', projector: 'projections', saga: 'sagas', subscription: 'subscriptions', 'event-aggregation': 'eventAggregations',
};

/**
 * Which way an ArchiMate relation can be drawn between two node kinds, if at all: as traced
 * (forward) or reversed. An actor is only ever served, so it is never the relation's source.
 */
function archiDirection(rel: string, s: string, t: string): 'forward' | 'reverse' | null {
  if (s !== 'person' && canDraw(rel, s, t) === 'forward') return 'forward';
  if (t !== 'person' && canDraw(rel, t, s) === 'forward') return 'reverse';
  return null;
}

/** The size a kind is placed at: its palette tool's, or a plain box for catalog-only kinds. */
function defaultSize(kind: string): { w: number; h: number } {
  const tool = ELEMENT_TOOLS.find((t) => t.kind === kind);
  return tool ? { w: tool.w, h: tool.h } : { w: ARCHI_W, h: ARCHI_H };
}

/** Node kind → the `type` the rename-element command expects (rename.ts). Absent ⇒ rename unsupported. */
const RENAME_TYPE: Record<string, string> = {
  component: 'boundedContext', aggregate: 'aggregate', entity: 'entity', 'value-object': 'value-object',
  person: 'actor', usecase: 'use-case', workflow: 'workflow', api: 'api', 'proxy-api': 'proxy-api',
  'external-system': 'external-system', 'ai-agent': 'ai-agent', 'mcp-gateway': 'mcp-gateway', rag: 'rag',
  'ui-app': 'ui-app', page: 'page', 'read-model': 'read-model', 'integration-event': 'integration-event',
  event: 'domain-event', policy: 'use-case', scheduler: 'scheduled-trigger',
  'content-type': 'content-type', 'content-store': 'content-store',
  model: 'model', 'query-service': 'query-service', service: 'domain-service', ui: 'ui', 'ui-shell': 'ui-shell', mockup: 'mockup',
  'button-group': 'button-group', 'custom-code': 'custom-code', 'code-table': 'code-table', 'feature-switch': 'feature-switch', document: 'document',
  notification: 'notification', note: 'note', group: 'area', area: 'area', transformation: 'transformation', url: 'url', 'dns-domain': 'dns-domain',
};

/**
 * Cross-view clipboard for bound mode. Shared across editor webviews via localStorage (every modux
 * editor is served from the same origin, so they share it), with an in-memory fallback for the same
 * webview when storage is unavailable. Copy in one view, paste in another → the target view ADDS the
 * same elements (their relations re-derive); paste in the SAME view → the elements are DUPLICATED.
 */
type ClipItem = { id: string; kind: string; label: string; x: number; y: number; w: number; h: number };
type ClipData = { sourceView: string; items: ClipItem[] };
const CLIP_KEY = 'modux-archi-clipboard';
let clipFallback: ClipData | null = null;
function writeClip(data: ClipData) {
  clipFallback = data;
  try { localStorage.setItem(CLIP_KEY, JSON.stringify(data)); } catch { /* storage unavailable: fall back to memory */ }
}
function readClip(): ClipData | null {
  try { const raw = localStorage.getItem(CLIP_KEY); if (raw) return JSON.parse(raw) as ClipData; } catch { /* ignore */ }
  return clipFallback;
}
/** The types with a removal of their own, which also takes them out of what holds them. */
const OWN_REMOVAL = new Set(['boundedContext', 'aggregate', 'entity', 'value-object', 'actor', 'use-case', 'workflow', 'api', 'external-system', 'system', 'service', 'domain-event', 'query-service', 'read-model', 'note', 'area']);

/** Distinguishes views that have no id yet, so same-webview paste still duplicates. */
let viewSeq = 0;

type Tool =
  | { kind: 'select' }
  | { kind: 'place'; el: ElementTool }
  | { kind: 'connect'; rel: string | null }; // rel null = magic connector

/** For searching: no case, no accents. */
const plain = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** What becomes classes. The plugin has the same list (`ElementCode.CODED`): what is not in it, it refuses. */
const CODED = ['useCases', 'aggregates', 'workflows', 'sagas', 'processes', 'domainServices', 'readModels', 'projections', 'queryServices', 'gateways',
  'integrationEvents', 'domainEvents', 'applicationEvents', 'scheduledTriggers', 'subscriptions', 'entities', 'valueObjects', 'codeTables', 'enums', 'pages',
  'models', 'uiAdapters', 'boundedContexts'] as const;

const TREE_MIN_KEY = 'modux-archi-tree-min';
const readTreeMin = () => { try { return localStorage.getItem(TREE_MIN_KEY) === '1'; } catch { return false; } };

@customElement('archi-shell')
export class ArchiShell extends LitElement {
  readonly _i18n = new LanguageController(this, { root: true });
  @state() private scene: Scene = structuredClone(EXAMPLE_SCENE);
  /**
   * SPIKE (vista libre): el modelo es la fuente de verdad; la VISTA solo dice qué
   * elementos muestra y dónde. No hay vistas especializadas — el usuario decide qué
   * incluir. La escena se resuelve: miembros de la vista → elementos del modelo.
   */
  @property({ attribute: false }) model: ModuxModel | null = null;
  /** The elements as they are stored: with them, everything the model accepts can be seen and edited. */
  @property({ attribute: false }) store: ModelStore | null = null;
  @property({ attribute: false }) view: ViewMembers = { members: [] };
  /** Which view this shell edits — distinguishes same-view (duplicate) from cross-view (add) paste. */
  @property() viewId?: string;
  /** The host can deploy and run the project: show ▶. */
  @property({ type: Boolean }) runnable = false;
  /** How to read every view of the project; without it, the analysis does not speak of views. */
  @property({ attribute: false }) loadViews?: () => Promise<ViewDocument[]>;
  @property({ attribute: false }) createView?: (name: string) => Promise<void>;
  @state() private viewingFiles = false;
  @state() private viewFilter = '';
  @state() private viewError = '';
  @state() private creatingView = false;
  /** What this view is called. */
  @property() viewName?: string;
  /** Something of the host takes the place of the properties (the matrix): what is selected stays in sight. */
  @property({ type: Boolean, reflect: true }) docked = false;
  private _viewKey = `v-${++viewSeq}-${Date.now()}`;
  /** Stable per-view key: the document's id when it has one, else a per-instance fallback. */
  private get vk() { return this.viewId ?? this._viewKey; }
  private get bound() { return !!this.model; }
  private emit(name: string, detail: unknown) { this.dispatchEvent(new CustomEvent(name, { detail, bubbles: true, composed: true })); }
  protected willUpdate(changed: PropertyValues) {
    if (this.bound && (changed.has('model') || changed.has('view'))) {
      this.scene = this.buildViewScene();
    }
  }
  /** kind de nodo → tipo del modelo (para rename-element). */
  private modelType(n: SceneNode) {
    return (this.bound ? this.catalogById().get(n.id)?.renameType : undefined) ?? RENAME_TYPE[n.kind] ?? n.kind;
  }
  /** Resuelve un id del modelo a { kind de nodo, label }, recorriendo el modelo proyectado. */
  private resolveElement(id: string): { kind: string; label: string } | null {
    const e = this.catalogById().get(id);
    return e ? { kind: e.kind, label: e.label } : null;
  }
  private _catalogIndex: { model: ModuxModel; byId: Map<string, CatalogEntry> } | null = null;
  private catalogById(): Map<string, CatalogEntry> {
    const m = this.model!;
    if (this._catalogIndex?.model !== m) this._catalogIndex = { model: m, byId: new Map(catalogEntries(m).map((e) => [e.id, e])) };
    return this._catalogIndex.byId;
  }
  private _states: { model: ModuxModel; FUTURE: Set<string>; DEPRECATED: Set<string> } | null = null;
  /** What is planned (drawn, never generated) and what is on its way out. */
  private states() {
    const m = this.model!, of = (state: ElementState) => (this.store ? idsIn(this.store, state) : new Set<string>());
    if (this._states?.model !== m) this._states = { model: m, FUTURE: of('FUTURE'), DEPRECATED: of('DEPRECATED') };
    return this._states;
  }
  /** Escena = miembros de la vista (resueltos contra el modelo) + relaciones entre ellos. */
  private buildViewScene(): Scene {
    const m = this.model!;
    const nodes: SceneNode[] = [], where = this.where(), states = this.states();
    for (const mem of this.view.members) {
      const el = this.resolveElement(mem.id); if (!el) continue;
      nodes.push({
        id: mem.id, label: el.label, kind: el.kind, symbol: BOUND_NEST[el.kind]?.stacked ? undefined : ARCHIMATE_SYMBOL[el.kind] ?? el.kind,
        x: mem.x, y: mem.y, w: mem.w, h: mem.h,
        fill: mem.fill ?? (el.kind === 'note' ? '#FEF9C3' : el.kind === 'area' ? '#F8FAFC' : LAYER[kindLayer(el.kind)].fill), stroke: '#5C5C5C',
        ...(states.DEPRECATED.has(mem.id) ? { struck: true, tooltip: t('archi.state.deprecatedTooltip') } : {}),
        ...(states.FUTURE.has(mem.id) ? { dashed: true, fill: mem.fill ?? '#FFFFFF', tooltip: t('archi.state.futureTooltip') } : {}),
        ...(mem.open ? { details: detailRows(m, mem.id) } : {}),
        ...((only) => (only ? { dashed: true, tooltip: t('archi.level.onlyDrawn', { name: only.label }) } : {}))(onlyDrawnIn(where, { ...this.dropped(el.kind, mem.id), id: mem.id })),
      });
    }
    // what holds others goes behind, the largest first: nothing disappears under a box that came later
    const back = (n: SceneNode) => (n.kind === 'area' ? 2 : HOLDERS.includes(n.kind) ? 1 : 0);
    nodes.sort((a, b) => back(b) - back(a) || (back(a) ? b.w * b.h - a.w * a.h : 0));
    const edges = viewEdges(m, new Map(this.view.members.map((x) => [x.id, x])));
    return { nodes, edges };
  }
  @state() private selectedId: string | null = null;
  @state() private selectedIds: string[] = [];
  @state() private edgePoints: Record<string, Point[]> = {};
  private routed?: { scene: Scene; manual: Record<string, Point[]>; points: Record<string, Point[]> };

  private get displayedBends() {
    if (!this.bound) return this.edgePoints;
    if (this.routed?.scene !== this.scene || this.routed.manual !== this.edgePoints) {
      this.routed = { scene: this.scene, manual: this.edgePoints, points: freeFormRoutes(this.displayScene, this.edgePoints) };
    }
    return this.routed.points;
  }

  @state() private collapsed = new Set<string>();
  /** The palette shows every ArchiMate concept, not only the usual ones. */
  @state() private allArchimate = false;
  @state() private tab: 'main' | 'all' | 'analysis' | 'appearance' | 'properties' = 'main';
  /** The other views of the project, read each time the analysis is opened. */
  @state() private views: ViewDocument[] | null = null;
  @state() private treeQuery = '';
  @state() private paletteQuery = '';
  /** The catalog is minimised to a strip. A preference of the person, so it holds across views. */
  @state() private treeMin = readTreeMin();
  @state() private paletteWidth = 236;

  @state() private tool: Tool = { kind: 'select' };
  @state() private menu: { x: number; y: number; src: SceneNode; tgt: SceneNode; opts: RelOption[] } | null = null;
  /** Bound mode: several model meanings fit the traced line — pick one. */
  @state() private connectMenu: { x: number; y: number; src: SceneNode; tgt: SceneNode; options: ConnectOption[] } | null = null;
  @state() private createMenu: { x: number; y: number; src: SceneNode; sx: number; sy: number } | null = null;
  @state() private createExpand: string | null = null;
  /** Which view to enter a level by: the ones there are, or a new one. Without `id`, the views of the whole. */
  @state() private levelMenu: { x: number; y: number; id?: string; views: ViewDocument[] } | null = null;
  /** What dropping here would mean, next to the pointer. */
  @state() private dropHint: { x: number; y: number; text: string; soft: boolean; box?: string } | null = null;
  /** The element whose deletion from the model waits for a second click. */
  @state() private confirming: string | null = null;
  /** The map and the legend, when somebody has chosen; otherwise they are there when there is room. */
  @state() private overlays: boolean | null = null;
  @state() private roomy = true;
  @state() private narrow = false;
  @state() private toast: string | null = null;
  @state() private ctx: { x: number; y: number; id: string; isEdge: boolean } | null = null;
  /** Side store for editable properties the SceneNode type doesn't carry (docs, key-value props). */
  @state() private meta: Record<string, { doc: string; props: { k: string; v: string }[] }> = {};
  /** Sticky palette tool (Shift-click keeps the tool selected after use, like Archi). */
  private sticky = false;
  /** Element being dragged from the palette onto the canvas (pointer-based; see beginPaletteDrag). */
  /** Catalog element being dragged from the tree onto the canvas (see beginCatalogDrag). */
  @state() private _catalogDrag: { entry: CatalogEntry; x: number; y: number; startX: number; startY: number; moved: boolean } | null = null;
  @state() private _paletteDrag: { el: ElementTool; x: number; y: number; startX: number; startY: number; moved: boolean } | null = null;
  /** Format painter: the fill to stamp onto clicked nodes (null = painter off). */
  @state() private painter: string | null = null;

  private seq = 0;
  private toastTimer = 0;

  connectedCallback() { super.connectedCallback(); window.addEventListener('keydown', this.onKey);
    for (const type of ['pointerdown', 'pointerup', 'pointercancel'] as const) window.addEventListener(type, this.onPress, true);
    this.watch.observe(this); }
  disconnectedCallback() { super.disconnectedCallback(); window.removeEventListener('keydown', this.onKey);
    for (const type of ['pointerdown', 'pointerup', 'pointercancel'] as const) window.removeEventListener(type, this.onPress, true);
    this.watch.disconnect(); this.stage = null; }
  /** The canvas and the whole: what floats over the drawing depends on the room there is. */
  private stage: { el: Element; w: number; h: number } | null = null;
  private watch = new ResizeObserver(() => {
    this.narrow = this.clientWidth < 1100;
    const el = this.stage?.el; if (!el) return;
    const { clientWidth: w, clientHeight: h } = el, shrank = w < this.stage!.w || h < this.stage!.h;
    this.stage = { el, w, h };
    this.roomy = w >= 620 && h >= 360;
    if (shrank && this.selectedId && !this.pressing) this.revealSelected();
  });
  protected firstUpdated() {
    const el = this.renderRoot.querySelector('.stage')!;
    this.stage = { el, w: el.clientWidth, h: el.clientHeight };
    this.watch.observe(el);
    this.readViews();
  }
  private onKey = (e: KeyboardEvent) => {
    if (e.key === 'Escape') { this.resetTool(); return; }
    if (this.menuOpen && ['ArrowDown', 'ArrowUp'].includes(e.key)) { e.preventDefault(); this.walk('.menu .mi', e.key === 'ArrowDown' ? 1 : -1); return; }
    const path = e.composedPath();
    const tag = (path[0] as HTMLElement | undefined)?.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;
    if (e.key === 'Enter' && tag === 'MODUX-CANVAS' && this.selectedId && this.canEnter(this.selectedId)) { e.preventDefault(); void this.enter(this.selectedId); return; }
    // Copy/paste: the canvas doesn't handle these, so act regardless of focus.
    if ((e.metaKey || e.ctrlKey) && (e.key === 'c' || e.key === 'C')) { this.copy(); return; }
    if ((e.metaKey || e.ctrlKey) && (e.key === 'v' || e.key === 'V')) { e.preventDefault(); this.paste(); return; }
    // The canvas handles its own Del / Ctrl+Z while focused; only act when focus is elsewhere.
    if (path.some((el) => (el as HTMLElement | undefined)?.tagName === 'MODUX-CANVAS')) return;
    if ((e.metaKey || e.ctrlKey) && (e.key === 'z' || e.key === 'Z')) { e.preventDefault(); e.shiftKey ? this.redo() : this.undo(); return; }
    if ((e.metaKey || e.ctrlKey) && (e.key === 'y' || e.key === 'Y')) { e.preventDefault(); this.redo(); return; }
    if (e.key === 'Delete' || e.key === 'Backspace') { if (this.selectedIds.length || this.selectedId) { e.preventDefault(); this.deleteSelected(); } }
  };

  static styles = css`
    :host { display: grid; grid-template-columns: var(--tree-w, 264px) 1fr var(--pal-w, 236px); grid-template-rows: 40px 1fr 224px;
      grid-template-areas: 'toolbar toolbar toolbar' 'tree canvas palette' 'tree props palette';
      height: 100vh; font-family: ui-sans-serif, system-ui, sans-serif; font-size: 13px; color: #1e293b; background: #eef1f5; }
    /* nothing selected: no properties, and the canvas takes their place */
    :host([noprops]) { grid-template-rows: 40px 1fr 0; }
    .toolbar { overflow-x:auto; grid-area: toolbar; display: flex; align-items: center; gap: 12px; padding: 0 14px;
      background: linear-gradient(#fbfcfe, #eef1f5); border-bottom: 1px solid #cbd5e1; }
    .toolbar .brand { font-weight: 700; color: #0f172a; }
    .toolbar .brand small { font-weight: 500; color: #526079; margin-left: 6px; }
    .toolbar .hint { font-size: 12px; color: #1d4ed8; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; min-width: 0; }
    .toolbar .spacer { flex: 1; }
    .toolbar button { font: inherit; border: 1px solid #cbd5e1; background: #fff; color: #334155; padding: 4px 10px; border-radius: 6px; cursor: pointer; white-space: nowrap; flex: none; }
    @media (max-width: 1099px) { .toolbar { gap: 6px; padding: 0 8px; } .toolbar button { padding: 4px 8px; font-size: 12px; } }
    .toolbar button.on { background: #2563eb; border-color: #2563eb; color: #fff; }
    .aligngrp { display: inline-flex; align-items: center; gap: 2px; padding: 0 6px; }
    .aligngrp button { padding: 3px 7px; font-size: 14px; line-height: 1; }
    .aligngrp .asep { width: 1px; height: 18px; background: #cbd5e1; margin: 0 4px; }
    .zoombar { position: absolute; right: 12px; top: 12px; z-index: 6; display: flex; flex-direction: column; gap: 3px; }
    .zoombar button { width: 30px; height: 28px; font-size: 15px; border: 1px solid #cbd5e1; background: rgba(255,255,255,.95); color: #334155; border-radius: 6px; cursor: pointer; box-shadow: 0 1px 3px rgba(0,0,0,.12); }
    .zoombar button:hover { background: #f1f5f9; }

    .panel { background: #f7f8fa; border: 1px solid #d5dbe3; overflow: hidden; display: flex; flex-direction: column; }
    .panel > header { font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: .04em; color: #526079;
      padding: 7px 10px; background: #eef1f5; border-bottom: 1px solid #d5dbe3; }
    .panel > .body { flex: 1; overflow: auto; }

    [data-system-diagram] { margin: 0 8px 6px; padding: 6px; color: #1d4ed8; background: #eff6ff; border: 1px solid #bfdbfe; border-radius: 6px; cursor: pointer; font: inherit; }
    #project-views { width: min(590px, 85vw); color: #172033; border: 0; border-radius: 12px; padding: 20px; }
    #project-views::backdrop { background: #0f172a55; }
    #project-views form, #project-views header { display: flex; align-items: center; gap: 8px; }
    #project-views h2 { margin: 0 auto 0 0; font-size: 18px; }
    #project-views input { box-sizing: border-box; flex: 1; width: 100%; padding: 8px; border: 1px solid #94a3b8; border-radius: 6px; font: inherit; }
    #project-views button { font: inherit; color: #1d4ed8; background: #eff6ff; border: 0; border-radius: 6px; cursor: pointer; padding: 8px; }
    #project-views .files { margin: 10px 0; max-height: 45vh; overflow-y: auto; }
    #project-views .files button { display: block; width: 100%; text-align: left; background: white; color: #172033; overflow-wrap: anywhere; }
    #project-views .files button:hover { background: #eff6ff; }
    #project-views small { display: block; margin-top: 3px; color: #475569; }
    #project-views header { margin-bottom: 12px; }
    #project-views [role=alert] { color: #991b1b; }
    #system-diagram { color: #172033; width: min(540px, 85vw); border: none; padding: 22px; border-radius: 12px; box-shadow: 0 16px 70px #0f172a40; }
    #system-diagram::backdrop { background: #0f172a55; }
    #system-diagram h2 { margin: 0; font-size: 18px; }
    #system-diagram p { color: #475569; line-height: 1.5; margin: 8px 0 14px; grid-column: 1/-1; }
    #system-diagram input[type=search] { width: 100%; padding: 8px 10px; border: 1px solid #94a3b8; border-radius: 6px; font: inherit; }
    #system-diagram .choices { margin: 12px 0; display: grid; grid-template-columns: repeat(auto-fit,minmax(195px,1fr)); gap: 4px; max-height: 46vh; overflow: auto; }
    #system-diagram label { display: flex; align-items: center; gap: 7px; padding: 8px; border-radius: 6px; cursor: pointer; }
    #system-diagram label:hover, #system-diagram label:has(:checked) { background: #eff6ff; }
    #system-diagram small { margin-left: auto; color: #475569; font-variant-numeric: tabular-nums; }
    #system-diagram .presets { display: flex; flex-wrap: wrap; gap: 5px; margin-bottom: 12px; }
    #system-diagram .presets button { font-size: 12px; background: #e8eef8; color: #1e4075; padding: 6px 9px; }
    #system-diagram footer { display: flex; justify-content: flex-end; gap: 10px; border-top: 1px solid #e2e8f0; padding-top: 14px; }
    #system-diagram button { font: inherit; padding: 8px 14px; border-radius: 6px; border: none; cursor: pointer; }
    #system-diagram [data-add-diagram] { background: #1d4ed8; color: white; }
    #system-diagram button:disabled { opacity: .5; cursor: default; }
    .tree { grid-area: tree; border-right: 1px solid #cbd5e1; }
    .tree header { display: flex; align-items: center; justify-content: space-between; }
    .treetoggle { border: 0; background: none; color: #526079; font-size: 13px; line-height: 1; padding: 2px 6px; border-radius: 4px; cursor: pointer; }
    .treetoggle:hover { background: #dbe3ee; color: #0f172a; }
    .treetoggle:focus-visible { outline: 2px solid #2563eb; }
    .tree.min { align-items: center; padding-top: 6px; gap: 8px; }
    .tree.min span { writing-mode: vertical-rl; font-size: 11px; font-weight: 700; letter-spacing: .05em; text-transform: uppercase; color: #526079; cursor: pointer; }
    .palette .treesearch { margin: 6px 8px 0; }
    .palette .pempty { padding: 14px 10px; color: #526079; }
    .tree .treesearch, .palette .treesearch { flex: none; }
    .treesearch { margin: 6px 8px; padding: 5px 8px; border: 1px solid #cbd5e1; border-radius: 6px; font: inherit; font-size: 12px; }
    .tree .treesearch:focus-visible { outline: 2px solid #2563eb; }
    .catalog-more { margin: 3px 8px 6px 26px; padding: 3px 8px; border: 1px solid #cbd5e1; border-radius: 4px; background: white; color: #155e75; cursor: pointer; }
    .matchbar { display: flex; align-items: center; gap: 4px; padding: 2px 9px; color: #334155; font-size: 12px; }
    .matchbar [role=status] { flex: 1; }
    .matchbar button { padding: 0 8px; border: 1px solid #cbd5e1; border-radius: 4px; background: white; font-size: 17px; }
    #catalog-hint { font-size: 11px; color: #475569; margin: 4px 9px 8px; }
    .row.match { display: grid; gap: 3px; white-space: normal; overflow-wrap: anywhere; padding: 8px 10px;
      border-top: 1px solid #d5dbe3; }
    .match .lbl { font-weight: 600; }
    .match small { color: #475569; font-size: 11px; }
    .match .where { color: #1d4ed8; }
    .match[aria-selected=true] { outline: 2px solid #2563eb; outline-offset: -2px; }
    .newany { margin: 0 8px 6px; font: inherit; font-size: 12px; color: #2563eb; border: 1px dashed #94a3b8; border-radius: 6px; background: none; padding: 4px 6px; }
    .row { display: flex; align-items: center; gap: 6px; padding: 3px 8px; cursor: pointer; white-space: nowrap; user-select: none; }
    .row:hover { background: #e7edf5; }
    .row.sel { background: #d6e4ff; box-shadow: inset 2px 0 0 #3b82f6; }
    .row .twisty { width: 12px; color: #5b6880; font-size: 10px; }
    .row .swatch { width: 13px; height: 13px; border-radius: 3px; border: 1px solid rgba(0,0,0,.25); flex: none; }
    .row .lbl { overflow: hidden; text-overflow: ellipsis; }
    .child { padding-left: 16px; }
    .row.folder { font-weight: 600; color: #334155; }
    .row.absent .lbl { color: #55627a; font-style: italic; }
    .row .out { margin-left: auto; font-size: 10px; color: #55627a; border: 1px solid #b6c2d2; border-radius: 4px; padding: 0 4px; flex: none; }
    .row.absent:hover .out { display: none; }
    .row .kindtag { color: #5b6880; font-size: 10.5px; flex: none; }
    .row.absent .swatch { opacity: .45; }
    .row .add { margin-left: auto; color: #5b6880; font-size: 12px; padding-right: 6px; visibility: hidden; }
    .row.absent:hover .add { visibility: visible; }
    .row.folder .fic { color: #5b6880; margin-right: 2px; }
    .row .count { margin-left: auto; color: #5b6880; font-size: 11px; font-weight: 400; padding-right: 6px; }
    .row .rel-ic { color: #5b6880; width: 13px; text-align: center; }

    .canvas-wrap { grid-area: canvas; display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden; background: #fff; border-left: 1px solid #d5dbe3; }
    .stage { position: relative; flex: 1; min-height: 0; overflow: hidden; }
    .route { flex: none; display: flex; align-items: center; gap: 4px; height: 30px; padding: 0 8px; background: #f7f8fa; border-bottom: 1px solid #d5dbe3; color: #526079; font-size: 12px; white-space: nowrap; overflow: hidden; }
    .route button { font: inherit; border: 0; background: none; color: #1d4ed8; padding: 3px 6px; border-radius: 4px; cursor: pointer; overflow: hidden; text-overflow: ellipsis; }
    .route button:hover:not(:disabled) { background: #dbeafe; } .route button:disabled { color: #526079; cursor: default; }
    .route b { color: #0f172a; padding: 0 4px; overflow: hidden; text-overflow: ellipsis; } .route .spacer { flex: 1; }
    .route .back, .route .in { border: 1px solid #b6c2d2; background: #fff; flex: none; } .route .in { background: #1d4ed8; border-color: #1d4ed8; color: #fff; max-width: 60%; } .route .in:hover { background: #1e40af !important; }
    .start { position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 14px; padding: 16px; pointer-events: none; text-align: center; color: #526079; }
    .start h2 { margin: 0; font-size: 18px; font-weight: 600; color: #0f172a; } .start p { margin: 0; }
    .start .ways { display: flex; flex-wrap: wrap; justify-content: center; gap: 12px; }
    .start button { pointer-events: auto; font: inherit; cursor: pointer; border: 1px solid #b6c2d2; border-radius: 8px; background: #fff; color: #1d4ed8; padding: 4px 10px; }
    .start .ways button { width: 168px; padding: 14px 12px; display: flex; flex-direction: column; align-items: center; gap: 6px; color: #0f172a; box-shadow: 0 1px 3px rgba(15,23,42,.08); }
    .start .ways .pico { width: 26px; height: 26px; } .start .ways small { color: #526079; font-size: 12px; line-height: 1.35; }
    .start button:hover { border-color: #2563eb; background: #f5f9ff; }
    :host :focus-visible { outline: 2px solid #1d4ed8; outline-offset: 1px; }
    modux-canvas { position: absolute; inset: 0; }
    .legend { position: absolute; left: 10px; bottom: 10px; z-index: 5; background: rgba(255,255,255,.92);
      border: 1px solid #d5dbe3; border-radius: 8px; padding: 8px 10px; display: flex; gap: 14px; font-size: 11px; box-shadow: 0 2px 8px rgba(0,0,0,.08); }
    .legend .k { display: flex; align-items: center; gap: 5px; color: #475569; }
    .legend .sw { width: 12px; height: 12px; border-radius: 3px; border: 1px solid rgba(0,0,0,.25); }

    .palette { grid-area: palette; border-left: 1px solid #cbd5e1; position: relative; }
    .presize { position: absolute; left: -3px; top: 0; bottom: 0; width: 7px; cursor: col-resize; z-index: 8; }
    .presize:hover, .presize.drag { background: rgba(37,99,235,.18); }
    .palette :where(button) { font: inherit; background: transparent; border: 0; text-align: left; }
    .palette button:focus-visible { outline: 2px solid #2563eb; outline-offset: -2px; }
    .palette .pfold { width: 100%; flex-wrap: wrap; }
    .palette .pgrid .pitem { box-sizing: border-box; }
    .palette .pgrid .pitem:has(.prel) { flex-basis: 152px; }
    .palette .pband { color: #1e4075; background: #e2ebfb; }
    .palette nav { display: flex; flex-wrap: wrap; gap: 3px; margin: 6px 6px 0; }
    .palette nav button { flex: auto; font-size: 12px; color: #1e4075; text-align: center;
      padding: 4px; background: #e2ebfb; border-radius: 4px; cursor: pointer; }
    .palette nav button:hover { background: #cbdffd; }
    .palette .pempty { overflow-wrap: anywhere; }
    .pgroup { font-size: 10px; font-weight: 700; text-transform: uppercase; letter-spacing: .04em; color: #475569; padding: 8px 10px 3px; }
    .pgroup.pfold { cursor: pointer; display: flex; align-items: center; gap: 4px; user-select: none; }
    .pgroup.pfold:hover { color: #64748b; }
    .pgroup .ptw { font-size: 8px; color: #475569; }
    .pgroup .pnote { text-transform: none; font-weight: 400; margin-left: auto; color: #52637a; font-size: 10px; padding-right: 4px; }
    .pitem { display: flex; align-items: center; gap: 7px; padding: 4px 10px; cursor: pointer; }
    .pgrid { display: flex; flex-wrap: wrap; gap: 2px 4px; padding: 2px 6px 6px; }
    .pgrid .pitem { padding: 4px 5px; gap: 5px; border-radius: 5px; flex: 1 1 max-content; min-width: min(100%, 98px); max-width: 100%; }
    .pgrid .pitem .lbl { min-width: 0; font-size: 12px; }
    .pgrid.lined .pitem { flex: 1 1 100%; display: grid; grid-template-columns: 17px 1fr; column-gap: 8px; padding: 5px 6px; align-items: start; }
    .pgrid.lined .pitem .lbl { white-space: normal; font-weight: 600; color: #0f172a; } .pitem small { grid-column: 2; color: #526079; font-size: 11.5px; line-height: 1.3; }
    .next { background: #eaf1fd; border-bottom: 1px solid #c9d8f0; padding-bottom: 4px; margin-top: 6px; } .next .pgroup { color: #1e40af; text-transform: none; letter-spacing: 0; font-size: 12px; }
    .pitem:hover { background: #e7edf5; }
    .pitem.on { background: #dbeafe; box-shadow: inset 2px 0 0 #2563eb; }
    .pitem .sw { width: 13px; height: 13px; border-radius: 3px; flex: none; border: 1px solid rgba(0,0,0,.25); }
    .pitem .dash { width: 20px; flex: none; }
    .pico { flex: none; }
    .prel { flex: none; }
    .menu .mi .pico, .menu .mi .prel, .menu .subl .prel { flex: none; vertical-align: middle; }
    .pitem .lbl { overflow-wrap: anywhere; white-space: normal; color: #334155; }

    .glance { flex: none; display: flex; gap: 4px; padding: 6px 10px; border-bottom: 1px solid #d5dbe3; background: #fff; overflow-x: auto; }
    .glance button { font: inherit; font-size: 12px; text-align: left; border: 1px dashed #b6c2d2; border-radius: 6px; background: none; color: #526079; padding: 3px 8px; cursor: pointer; white-space: nowrap; flex: 1 0 auto; max-width: 190px; overflow: hidden; text-overflow: ellipsis; }
    .glance button.has { border-style: solid; background: #f5f9ff; color: #0f172a; } .glance small { display: block; font-size: 10.5px; color: #526079; } .glance button:hover { border-color: #2563eb; }
    .whereabouts { flex: none; display: flex; align-items: center; flex-wrap: wrap; gap: 3px; padding: 5px 12px 0; font-size: 12px; color: #526079; } .whereabouts > button:not(.addprop) { font: inherit; border: 0; background: none; color: #1d4ed8; cursor: pointer; padding: 1px 3px; border-radius: 3px; }
    .whereabouts b { color: #0f172a; } .whereabouts .stray { color: #92400e; background: #fef3c7; border-radius: 4px; padding: 1px 6px; margin-left: 8px; } .whereabouts .addprop { padding: 1px 8px; } .whereabouts .code { margin-left: auto; }
    .props { grid-area: props; min-height: 0; border-top: 1px solid #cbd5e1; border-left: 1px solid #d5dbe3; }
    .tabs { display: flex; gap: 2px; background: #eef1f5; border-bottom: 1px solid #d5dbe3; padding: 4px 8px 0; }
    .tabs button { font: inherit; font-size: 12px; border: 1px solid transparent; border-bottom: none; background: none; color: #526079;
      padding: 5px 12px; border-radius: 6px 6px 0 0; cursor: pointer; }
    .tabs button.on { background: #f7f8fa; border-color: #d5dbe3; color: #0f172a; font-weight: 600; }
    .form { padding: 12px 14px; display: grid; grid-template-columns: 96px 1fr; gap: 9px 12px; align-items: center; max-width: 640px; }
    @media (max-width: 1099px) { .form { grid-template-columns: 84px minmax(0, 1fr); padding: 10px; } .tabs button { padding: 5px 7px; white-space: nowrap; } }
    .form label { color: #526079; font-size: 12px; }
    .form input, .form textarea, .form .ro, .form select { font: inherit; border: 1px solid #cbd5e1; border-radius: 6px; padding: 5px 8px; background: #fff; color: #1e293b; }
    .form .ro { background: #f1f5f9; color: #475569; }
    .form textarea { resize: vertical; min-height: 46px; }
    .form .sec { grid-column: 1 / -1; margin-top: 6px; padding-top: 8px; border-top: 1px solid #e2e8f0; color: #526079; font-size: 12px; font-weight: 600; display: flex; justify-content: space-between; align-items: center; }
    .form .sec button, .form .rowx button { border: 1px solid #cbd5e1; background: #fff; border-radius: 5px; font: inherit; font-size: 12px; padding: 1px 7px; cursor: pointer; color: #475569; }
    .form .rowx { grid-column: 1 / -1; display: grid; grid-template-columns: 1fr 110px auto; gap: 6px; align-items: center; }
    .form .rowx.step { grid-template-columns: 1fr auto auto auto; }
    .form .rowx.fact { grid-template-columns: 1fr auto; padding-left: 12px; }
    .pband { margin: 10px 0 2px; padding: 5px 8px; background: #e2e8f0; border-radius: 5px; color: #334155; font-size: 12px; font-weight: 600; }
    .form .fieldrow .flags { grid-column: 1 / -1; display: flex; gap: 10px; align-items: center; color: #526079; font-size: 12px; padding-bottom: 4px; }
    .form .fieldrow .flags label { display: inline-flex; gap: 4px; align-items: center; }
    .form .fieldrow .flags select { flex: 1; min-width: 0; }
    .form .rowx textarea { grid-column: 1 / -1; min-height: 34px; }
    .form .rowx .kind { color: #5b6880; font-size: 11px; margin-left: 6px; }
    .analysis h4 { margin: 10px 0 4px; font-size: 12px; } .analysis .ro { color: #526079; font-weight: normal; }
    .analysis .use { display: block; width: 100%; text-align: left; border: 0; background: none; padding: 3px 4px; font: inherit; color: inherit; cursor: pointer; border-radius: 4px; }
    .analysis .use:hover { background: #e2e8f0; }
    .form .hintx { grid-column: 1 / -1; color: #5b6880; font-size: 12px; }
    .form .check { display: flex; align-items: center; gap: 6px; color: #1e293b; }
    .empty { padding: 22px; color: #5b6880; }
    .colorrow { display: flex; align-items: center; gap: 8px; }
    .colorrow input[type=color] { width: 34px; height: 26px; padding: 0; border: 1px solid #cbd5e1; border-radius: 6px; background: #fff; }
    .proptable { padding: 12px 14px; display: flex; flex-direction: column; gap: 6px; max-width: 520px; }
    .proprow { display: grid; grid-template-columns: 1fr 1fr 28px; gap: 6px; }
    .proprow input { font: inherit; border: 1px solid #cbd5e1; border-radius: 6px; padding: 5px 8px; }
    .proprow .del { border: 1px solid #cbd5e1; background: #fff; border-radius: 6px; cursor: pointer; color: #526079; }
    .addprop { align-self: start; font: inherit; font-size: 12px; border: 1px dashed #94a3b8; background: none; color: #2563eb; border-radius: 6px; padding: 5px 10px; cursor: pointer; }
    .ctxback { position: fixed; inset: 0; z-index: 59; }
    .menu .mi.sub { padding-left: 8px; color: #475569; }
    .menu .subl { display: inline-flex; align-items: center; gap: 6px; margin-left: 18px; }

    .menu { position: fixed; z-index: 60; background: #fff; border: 1px solid #cbd5e1; border-radius: 8px;
      box-shadow: 0 8px 28px rgba(0,0,0,.18); padding: 4px; min-width: 190px; font-size: 13px; }
    .menu .mhead { font-size: 11px; color: #5b6880; padding: 4px 8px; }
    .menu .mi { display: flex; align-items: center; gap: 8px; padding: 5px 8px; border-radius: 5px; cursor: pointer; }
    .menu button.mi { width: 100%; font: inherit; color: inherit; text-align: left; border: 0; background: none; }
    .menu .mi.two { flex-direction: column; align-items: flex-start; gap: 1px; } .menu .mi small { font-size: 11px; color: #526079; } .menu .mi small.access { color: #92400e; font-weight: 600; } .menu .mi.danger { color: #b91c1c; border-top: 1px solid #e2e8f0; border-radius: 0 0 5px 5px; }
    .menu .mnote { padding: 5px 8px; font-size: 11.5px; color: #526079; border-top: 1px solid #e2e8f0; max-width: 260px; }
    .menu .mi:hover, .menu .mi:focus-visible { background: #dbeafe; }
    .menu .mi .rev { font-size: 10px; color: #5b6880; margin-left: auto; }
    .toast[data-refused] { background: #7f1d1d; }
    .toast { position: fixed; top: 92px; left: 50%; transform: translateX(-50%); z-index: 70; background: #1f2937; color: #fff;
      padding: 8px 14px; border-radius: 8px; font-size: 13px; box-shadow: 0 6px 20px rgba(0,0,0,.2); }
    .drop-hint { position: fixed; transform: translateX(-50%); z-index: 81; pointer-events: none; background: #1d4ed8; color: #fff; padding: 4px 10px; border-radius: 6px; font-size: 12px; font-weight: 600; box-shadow: 0 4px 14px rgba(0,0,0,.25); white-space: nowrap; }
    .drop-hint.soft { background: #92400e; }
    .drag-ghost { position: fixed; transform: translate(-50%, -50%); z-index: 80; pointer-events: none;
      background: #1e293b; color: #fff; padding: 3px 9px; border-radius: 6px; font-size: 11px; box-shadow: 0 4px 14px rgba(0,0,0,.25); }
  `;

  // ---- helpers -------------------------------------------------------------
  private node(id: string | null) { return this.scene.nodes.find((n) => n.id === id) ?? null; }
  private selectedNode() { return this.node(this.selectedId); }
  private select(id: string | null) { this.selectedId = id; this.selectedIds = id ? [id] : []; this.ctx = null; }
  /** Ctrl/Cmd-click: add or remove from the selection; the clicked node becomes primary. */
  private toggleSel(id: string) {
    const has = this.selectedIds.includes(id);
    this.selectedIds = has ? this.selectedIds.filter((x) => x !== id) : [...this.selectedIds, id];
    this.selectedId = this.selectedIds.includes(id) ? id : (this.selectedIds[this.selectedIds.length - 1] ?? null);
  }
  private onMultiToggle = (e: Event) => this.toggleSel((e as CustomEvent).detail.id);
  private onBoxed = (e: Event) => { const ids = (e as CustomEvent).detail.ids as string[]; this.selectedIds = ids; this.selectedId = ids[0] ?? null; };
  private onSelCleared = () => { this.selectedIds = []; this.selectedId = null; };
  private resetTool() { this.tool = { kind: 'select' }; this.menu = null; this.connectMenu = null; this.createMenu = null; this.createExpand = null; this.sticky = false; this.ctx = null; this.painter = null; this.levelMenu = null; this.dropHint = null; this.confirming = null; }
  /** Select a palette tool; Shift-click makes it sticky (stays active after one use). */
  private pickTool(t: Tool, e: MouseEvent) { this.sticky = e.shiftKey; this.tool = t; this.menu = null; this.createMenu = null; }
  private metaOf(id: string) { return this.meta[id] ?? { doc: '', props: [] }; }
  private patchMeta(id: string, patch: Partial<{ doc: string; props: { k: string; v: string }[] }>) {
    this.meta = { ...this.meta, [id]: { ...this.metaOf(id), ...patch } };
  }
  private flash(msg: string, refused = false, ms = 2600) {
    this.toast = msg; this.refused = refused; clearTimeout(this.toastTimer);
    this.toastTimer = window.setTimeout(() => (this.toast = null), ms);
  }
  private validator = (s: string, t: string, rel: string | null) => {
    // bound: the magic connector asks the model what a line means; an armed relation must fit
    // the ArchiMate matrix (and never start at an actor)
    if (this.bound && (isInfrastructure(s) || isInfrastructure(t))) return false;
    if (this.bound) return rel === null || archiDirection(rel, s, t) !== null;
    return rel === null ? validRelations(s, t).length > 0 : canDraw(rel, s, t) !== null;
  };

  /** Map the shell's tool to the canvas's tool contract. */
  private get canvasTool(): CanvasTool {
    const t = this.tool;
    if (t.kind === 'place') return { kind: 'place', nodeKind: t.el.kind, w: t.el.w, h: t.el.h };
    if (t.kind === 'connect') return { kind: 'connect', rel: t.rel };
    return { kind: 'select' };
  }

  // ---- editing loop: apply the canvas's mutations + undo/redo -------------
  private history: { scene: Scene; edgePoints: Record<string, Point[]> }[] = [];
  private future: { scene: Scene; edgePoints: Record<string, Point[]> }[] = [];
  private snap() { return { scene: structuredClone(this.scene), edgePoints: structuredClone(this.edgePoints) }; }
  /**
   * Call before any mutation of the free scene so it can be undone. On a view of the model the host
   * keeps the history: a gesture there changes the view and the model, and only the host has both.
   */
  private commit() { if (this.bound) return; this.history = [...this.history, this.snap()].slice(-60); this.future = []; }
  /** The IDE host re-dispatches Cmd/Ctrl+Z here (macOS IntelliJ grabs it before the webview). */
  hostUndo() { this.undo(); }
  /** Selects an element from outside the shell, and brings it into sight when the view holds it. */
  /** Elements that are about to be in the model, in rows under what the view has. */
  hostDraw(elements: { id: string; kind: string }[]) {
    const fresh = elements.filter((e) => !this.view.members.some((m) => m.id === e.id));
    if (!fresh.length) return;
    const all = this.view.members, GAP = 40, PER_ROW = 6;
    const left = all.length ? Math.min(...all.map((m) => m.x - m.w / 2)) : 0;
    let top = all.length ? Math.max(...all.map((m) => m.y + m.h / 2)) + GAP : 0;
    const members = [...all];
    for (let i = 0; i < fresh.length; i += PER_ROW) {
      const row = fresh.slice(i, i + PER_ROW).map((e) => ({ id: e.id, ...defaultSize(e.kind) }));
      let x = left;
      for (const { id, w, h } of row) { members.push({ id, x: snapValue(x + w / 2), y: snapValue(top + h / 2), w, h }); x += w + GAP; }
      top += Math.max(...row.map((r) => r.h)) + GAP;
    }
    this.view = { members };
    this.emit('view-changed', { view: this.view });
  }
  hostReview(id: string) { this.hostShow(id); this.openTab('all'); }
  hostShow(id: string) { this.select(id); this.revealSelected(); }
  hostRedo() { this.redo(); }
  /** Same story for Cmd/Ctrl+C/V — the IDE grabs the clipboard keys before the webview sees them. */
  hostCopy() { this.copy(); }
  hostPaste() { this.paste(); }
  /** The bends the user gave the connections of a bound view: part of what the host undoes. */
  get bends(): Record<string, Point[]> { return this.edgePoints; }
  set bends(points: Record<string, Point[]>) { this.edgePoints = points; }
  private undo() {
    if (this.bound) { this.emit('history-undo', null); return; }
    const prev = this.history.at(-1); if (!prev) return;
    this.future = [this.snap(), ...this.future];
    this.history = this.history.slice(0, -1);
    this.scene = prev.scene; this.edgePoints = prev.edgePoints;
  }
  private redo() {
    if (this.bound) { this.emit('history-redo', null); return; }
    const nxt = this.future[0]; if (!nxt) return;
    this.history = [...this.history, this.snap()];
    this.future = this.future.slice(1);
    this.scene = nxt.scene; this.edgePoints = nxt.edgePoints;
  }

  private patchNodes(fn: (n: SceneNode) => SceneNode) { this.scene = { ...this.scene, nodes: this.scene.nodes.map(fn) }; }
  private descendantsOf(id: string): SceneNode[] {
    const out: SceneNode[] = [], stack = [id];
    while (stack.length) {
      const pid = stack.pop()!;
      for (const n of this.scene.nodes) if (n.parentId === pid) { out.push(n); stack.push(n.id); }
    }
    return out;
  }
  private moveNodes(moves: { id: string; x: number; y: number }[]) {
    if (this.bound) {
      const byId = new Map(moves.map((m) => [m.id, { x: m.x, y: m.y }]));
      // A context carries what sits inside its box, as in free mode: otherwise moving it leaves
      // its aggregates behind, still owned but drawn outside.
      for (const mv of moves) {
        const box = this.view.members.find((mem) => mem.id === mv.id);
        if (!box || ![...HOLDERS, 'area'].includes(this.node(mv.id)?.kind ?? '')) continue;
        const dx = mv.x - box.x, dy = mv.y - box.y;
        if (!dx && !dy) continue;
        for (const mem of heldBy(this.view.members, box.id)) if (!byId.has(mem.id)) byId.set(mem.id, { x: mem.x + dx, y: mem.y + dy });
      }
      this.view = { members: this.view.members.map((mem) => byId.has(mem.id) ? { ...mem, ...byId.get(mem.id)! } : mem) };
      this.emit('view-changed', { view: this.view });
      return;
    }
    this.commit();
    // Moving a container carries its whole subtree by the same delta.
    const all = new Map(moves.map((mv) => [mv.id, mv]));
    for (const mv of moves) {
      const n = this.node(mv.id); if (!n) continue;
      const dx = mv.x - n.x, dy = mv.y - n.y;
      if (dx === 0 && dy === 0) continue;
      for (const d of this.descendantsOf(mv.id)) all.set(d.id, { id: d.id, x: d.x + dx, y: d.y + dy });
    }
    this.patchNodes((n) => (all.has(n.id) ? { ...n, x: all.get(n.id)!.x, y: all.get(n.id)!.y } : n));
  }
  /** Align the multi-selection to the primary selection's edge/centre (Archi's align tools). */
  private align(mode: 'left' | 'centerH' | 'right' | 'top' | 'middleV' | 'bottom') {
    const primary = this.node(this.selectedId);
    if (!primary || this.selectedIds.length < 2) return;
    const moves = this.selectedIds.map((id) => this.node(id)).filter((n): n is SceneNode => !!n).map((n) => {
      let { x, y } = n;
      if (mode === 'left') x = primary.x - primary.w / 2 + n.w / 2;
      else if (mode === 'centerH') x = primary.x;
      else if (mode === 'right') x = primary.x + primary.w / 2 - n.w / 2;
      else if (mode === 'top') y = primary.y - primary.h / 2 + n.h / 2;
      else if (mode === 'middleV') y = primary.y;
      else if (mode === 'bottom') y = primary.y + primary.h / 2 - n.h / 2;
      return { id: n.id, x, y };
    });
    this.moveNodes(moves);
  }
  private onNodeMoved = (e: Event) => {
    const d = (e as CustomEvent).detail; this.moveNodes([d]);
    if (this.bound) this.settle(d.id); else this.maybeNest(d.id);
  };
  private onNodesMoved = (e: Event) => {
    const { moves, grabbed } = (e as CustomEvent).detail as { moves: { id: string; x: number; y: number }[]; grabbed?: string[] };
    this.moveNodes(moves);
    if (this.bound) for (const id of grabbed ?? moves.map((m) => m.id)) this.settle(id);
  };

  // ---- what a drop means ---------------------------------------------------
  private where(boxes = this.view.members): Where {
    return { model: this.model!, boxes, kindOf: (id) => this.catalogById().get(id)?.kind ?? this.pendingKinds.get(id),
      labelOf: (id) => this.catalogById().get(id)?.label ?? id };
  }
  private dropped(kind: string, id?: string): Dropped {
    const entry = id ? this.catalogById().get(id) : undefined;
    return { id, kind, ownerId: entry?.ownerId, scoped: !!(entry ? entry.contextType : BOUND_CONTEXT_TYPE[kind] ?? BOUND_CREATE_IN_CONTEXT[kind]),
      // what exists already is a piece of what it is a piece of: moving its box does not change that
      ...(id ? {} : { pieceOf: BOUND_NEST[kind]?.in }) };
  }
  /**
   * An element dropped inside a context belongs to it; a context or a system inside a system is part of
   * it; a module, or the one of a context, inside a service is deployed there. The drop is the
   * modelling gesture, not just placement. Dropping it outside again does not detach it, which keeps
   * an accidental drag from orphaning anything. The hint shown while dragging comes from the same rule.
   */
  private settle(id: string, name?: string, fresh = false) {
    const kind = this.where().kindOf(id), box = this.view.members.find((m) => m.id === id);
    if (!kind || !box) return;
    const entry = this.catalogById().get(id), land = landing(this.where(), this.dropped(kind, id), box.x, box.y);
    const said: string[] = [];
    for (const tie of land.ties) {
      if (tie.now) continue;
      if (tie.how === 'part') this.cmd({ kind: kind === 'system' ? 'set-system-parent' : 'set-context-system', id, parentSystemId: tie.id });
      else if (tie.how === 'deployed') { if (!tie.moduleId) continue; this.cmd({ kind: 'add-service-module', id: tie.id, targetId: tie.moduleId }); }
      else if (tie.how === 'belongs') {
        const type = entry?.contextType ?? BOUND_CONTEXT_TYPE[kind];
        if (!type) continue; // it was created in it
        this.cmd({ kind: 'set-element-context', type, id, boundedContextId: tie.id });
      } else continue;
      const element = entry?.label ?? name ?? id;
      said.push(tie.how === 'deployed' ? t('archi.toast.deployedIn', { module: element, service: tie.label }) : t('archi.toast.movedToContext', { element, context: tie.label }));
    }
    if (said.length) this.flash(said.join(' · '), false, said.length > 1 ? 4000 : undefined);
    if (land.over && HOLDERS.includes(land.over.kind) && (fresh || said.length)) {
      const members = makeRoom(fresh && HOLDERS.includes(kind) ? besideOthers(this.view.members, id, land.over.id, this.where().kindOf) : this.view.members, id, land.over.id, this.where().kindOf);
      if (members.some((m, i) => m.x !== this.view.members[i].x || m.y !== this.view.members[i].y || m.w !== this.view.members[i].w || m.h !== this.view.members[i].h)) {
        this.view = { members };
        this.emit('view-changed', { view: this.view });
      }
    }
  }
  /** What the hint says of a drop. `soft`: it would only be drawn there. */
  private tellLanding(what: Dropped, land: Landing): { text: string; soft: boolean; box?: string } | null {
    const fresh = land.ties.filter((x) => !x.now), kept = land.ties.filter((x) => x.now);
    const box = land.ties.at(-1)?.id ?? land.over?.id;
    if (fresh.length) return { box, soft: false, text: fresh.map((x) => t(`archi.drop.${x.how}`, { name: x.label })).join(' · ') };
    if (kept.length) return { box, soft: false, text: t('archi.drop.still', { name: kept.at(-1)!.label }) };
    const inside = what.pieceOf ?? (BOUND_CREATE_IN_CONTEXT[what.kind] ? ['component'] : []);
    if (!what.id && inside.length && !BOUND_CREATE[what.kind]) return { soft: true, text: t('archi.drop.needs', { kinds: inside.map(catalogKindLabel).join(', ') }) };
    const owner = what.ownerId && this.catalogById().get(what.ownerId)?.label;
    if (owner) return { box, soft: true, text: t('archi.drop.still', { name: owner }) };
    if (land.over) return { box, soft: true, text: t(what.kind === 'deployment' && land.over.kind === 'system' ? 'archi.drop.serviceInSystem' : 'archi.drop.onlyDrawn', { name: land.over.label }) };
    return what.id ? null : { soft: false, text: t('archi.drop.loose') };
  }
  private hintAt(what: Dropped, at: { x: number; y: number }, client: { x: number; y: number }) {
    if (!this.bound) return;
    const told = this.tellLanding(what, landing(this.where(), what, at.x, at.y));
    this.dropHint = told && { ...told, x: client.x, y: client.y };
  }
  /** Over the canvas, what would receive it; anywhere else, nothing. */
  private hintUnder(what: Dropped, e: PointerEvent) {
    const c = this.canvasEl, r = c?.getBoundingClientRect();
    if (!c || !r || e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) { this.dropHint = null; return; }
    this.hintAt(what, c.sceneFromClient(e.clientX, e.clientY), { x: e.clientX, y: e.clientY });
  }
  private onNodeDragging = (e: Event) => {
    const d = (e as CustomEvent).detail as { id: string; x: number; y: number; clientX: number; clientY: number };
    const kind = this.node(d.id)?.kind;
    if (kind) this.hintAt(this.dropped(kind, d.id), d, { x: d.clientX, y: d.clientY });
  };
  private onPlacing = (e: Event) => {
    const d = (e as CustomEvent).detail as { x: number; y: number; clientX: number; clientY: number };
    if (this.tool.kind === 'place') this.hintAt(this.dropped(this.tool.el.kind), d, { x: d.clientX, y: d.clientY });
  };
  private readonly cargoOf = (id: string): string[] => (this.bound && HOLDERS.includes(this.node(id)?.kind ?? '') ? heldBy(this.view.members, id).map((b) => b.id) : []);

  // ---- levels ----------------------------------------------------------------
  private canEnter(id: string): boolean { return !!this.loadViews && LEVELS.includes(this.catalogById().get(id)?.kind ?? '') && levelViewId(id) !== this.viewId; }
  /** Goes inside a system, a service or a context: by its view, by one that already draws it, or by a new one. */
  private async enter(id: string, at?: { x: number; y: number }) {
    this.ctx = null;
    const views = await this.freshViews(), { own, others } = viewsOf(this.model!, id, views, this.viewId);
    if (own) { this.emit('view-chosen', { path: own.path }); return; }
    const r = this.canvasEl!.getBoundingClientRect();
    this.levelMenu = { id, views: others, x: at?.x ?? r.left + 12, y: at?.y ?? r.top + 8 };
    void this.focusMenu();
  }
  private async openOuter(e: MouseEvent) {
    const r = (e.currentTarget as HTMLElement).getBoundingClientRect();
    const views = outerViews(this.model!, await this.freshViews()).filter((v) => !this.viewId || v.viewId !== this.viewId);
    if (views.length === 1) { this.emit('view-chosen', { path: views[0].path }); return; }
    this.levelMenu = { views, x: r.left, y: r.bottom + 4 };
    void this.focusMenu();
  }
  private async freshViews(): Promise<ViewDocument[]> {
    try { this.views = await this.loadViews?.() ?? null; } catch { this.views = null; }
    return this.views ?? [];
  }
  private createLevel(id: string) {
    this.levelMenu = null;
    const kindOf = (x: string) => this.catalogById().get(x)?.kind ?? '';
    this.emit('view-wanted', { viewId: levelViewId(id), name: t('archi.level.viewName', { name: this.catalogById().get(id)?.label ?? id }),
      members: levelBoxes(this.model!, id, (x) => defaultSize(kindOf(x)), kindOf(id) !== 'system' ? []
        : heldBy(this.view.members, id).map((b) => b.id).filter((x) => kindOf(x) === 'deployment' && !pathOf(this.model!, x).slice(0, -1).length)) });
  }
  private get menuOpen() { return !!(this.levelMenu || this.connectMenu || this.menu || this.ctx || this.createMenu); }
  private async focusMenu() { await this.updateComplete; (this.renderRoot.querySelector('.menu .mi') as HTMLElement | null)?.focus(); }
  /** Moves the focus through a list of things, round and round. */
  private walk(selector: string, by: number) {
    const all = [...this.renderRoot.querySelectorAll<HTMLElement>(selector)]; if (!all.length) return;
    const at = all.indexOf((this.renderRoot as ShadowRoot).activeElement as HTMLElement);
    all[at < 0 ? (by > 0 ? 0 : all.length - 1) : (at + by + all.length) % all.length].focus();
  }

  // ---- the keyboard, and what one starts with ---------------------------------
  /** Creates an element where it makes sense from what is selected, and leaves its name ready to be written. */
  private placeByKeyboard(el: ElementTool) {
    if (!this.bound) { this.pickTool({ kind: 'place', el }, new MouseEvent('click')); return; }
    const { w, h } = el, where = this.where(), from = this.view.members.find((m) => m.id === this.selectedId);
    const around = from ? [from, ...this.view.members.filter((b) => heldBy(this.view.members, b.id).some((x) => x.id === from.id)).sort((a, b) => a.w * a.h - b.w * b.h)] : [];
    const nest = BOUND_NEST[el.kind]?.in;
    const piece = around.find((b) => nest?.includes(where.kindOf(b.id) ?? ''));
    let at = piece && { x: piece.x, y: piece.y };
    for (const b of at ? [] : around) {
      const kind = where.kindOf(b.id) ?? '';
      if (!HOLDERS.includes(kind)) continue;
      const spot = spotInside(this.view.members, b.id, w, h);
      const members = growDown(this.view.members, b.id, spot.y + h / 2);
      const holds = landing(this.where(members), this.dropped(el.kind), spot.x, spot.y).ties.length || el.kind === 'deployment' && kind === 'system';
      if (!holds) continue;
      this.view = { members };
      at = spot;
      break;
    }
    if (!at) {
      const c = this.canvasEl!, r = c.getBoundingClientRect(), centre = c.sceneFromClient(r.left + r.width / 2, r.top + r.height / 2);
      at = this.freeSpot(snapValue(centre.x), snapValue(centre.y), w, h);
    }
    const n = this.addNodeAt(el, at.x, at.y);
    if (this.selectedId === n.id) void this.nameIt();
  }
  private async nameIt() {
    this.tab = 'main';
    // the host answers with the new model first
    for (let i = 0; i < 20 && !this.catalogById().has(this.selectedId ?? ''); i++) await new Promise((done) => setTimeout(done, 15));
    await this.updateComplete;
    const input = this.renderRoot.querySelector('.props .form input') as HTMLInputElement | null;
    input?.focus(); input?.select();
    this.revealSelected();
  }
  private startWith(kind: string) { const el = ELEMENT_TOOLS.find((x) => x.kind === kind); if (el) this.placeByKeyboard(el); }

  // ---- out of the model --------------------------------------------------------
  /** What still names it, besides what lets go of it on its own: then it cannot be deleted. */
  private holding(id: string): string[] {
    if (!this.store) return [];
    const owner = this.catalogById().get(id)?.ownerId;
    return whereUsed(this.store, id).usedBy.filter((u) => u.id !== owner && !['archimateRelations', 'roles', 'workshops', 'stories'].includes(u.type)).map((u) => u.name);
  }
  private deleteFromModel(id: string) {
    const type = this.catalogById().get(id)?.renameType, at = this.stored(id);
    this.ctx = null; this.confirming = null;
    for (const line of this.model?.archimateRelations ?? []) if (line.sourceId === id || line.targetId === id) this.cmd({ kind: 'remove-archimate-relation', id: line.id });
    if (type && OWN_REMOVAL.has(type)) this.cmd({ kind: `remove-${type}`, id });
    else if (at) this.cmd({ kind: 'remove-element', type: at.type, id });
    this.view = { members: this.view.members.filter((m) => m.id !== id) };
    this.emit('view-changed', { view: this.view });
    this.select(null);
  }
  /** The innermost bounded context of this view whose box holds the point. */
  private contextAt(x: number, y: number, excludeId?: string): SceneNode | undefined {
    return this.scene.nodes
      .filter((c) => c.kind === 'component' && c.id !== excludeId
        && Math.abs(x - c.x) < c.w / 2 && Math.abs(y - c.y) < c.h / 2)
      .sort((a, b) => a.w * a.h - b.w * b.h)[0];
  }
  /**
   * Kinds minted from the palette in this session, by id: a fresh element is not in the projected
   * model until the host re-derives it, so its store type comes from the palette kind meanwhile.
   */
  private pendingKinds = new Map<string, string>();
  /**
   * A centre near (x, y) where a w×h box overlaps nothing in the view — so double-clicking several
   * catalog elements lays them out instead of stacking them. Walks square rings outwards.
   */
  private freeSpot(x: number, y: number, w: number, h: number): { x: number; y: number } {
    const GAP = 24;
    const clear = (cx: number, cy: number) => this.view.members.every((m) =>
      Math.abs(cx - m.x) >= (w + m.w) / 2 + GAP || Math.abs(cy - m.y) >= (h + m.h) / 2 + GAP);
    const sx = w + GAP, sy = h + GAP;
    for (let ring = 0; ring <= 12; ring++) {
      for (let i = -ring; i <= ring; i++) {
        for (const [dx, dy] of [[i, -ring], [i, ring], [-ring, i], [ring, i]]) {
          const cx = x + dx * sx, cy = y + dy * sy;
          if (clear(cx, cy)) return { x: cx, y: cy };
        }
      }
    }
    return { x, y };
  }

  // Dropping a node inside a container simply nests it (no relationship dialog).
  private setParentId(id: string, parentId: string | undefined) { this.patchNodes((n) => (n.id === id ? { ...n, parentId } : n)); }
  private containerAt(node: SceneNode) {
    return this.scene.nodes.find((c) => c.container && c.id !== node.id && c.id !== node.parentId
      && Math.abs(node.x - c.x) < c.w / 2 && Math.abs(node.y - c.y) < c.h / 2);
  }
  private maybeNest(id: string) {
    const n = this.node(id); if (!n) return;
    const c = this.containerAt(n);
    if (c) this.setParentId(id, c.id);
  }
  private onNodeResized = (e: Event) => {
    const d = (e as CustomEvent).detail;
    if (this.bound) {
      // the scene is derived from the view: a resize has to land in the view, or the next
      // projection puts the old size back
      this.view = { members: this.view.members.map((mem) => (mem.id === d.id ? { ...mem, x: d.x, y: d.y, w: d.w, h: d.h } : mem)) };
      this.emit('view-changed', { view: this.view });
      return;
    }
    this.commit();
    this.patchNodes((n) => (n.id === d.id ? { ...n, x: d.x, y: d.y, w: d.w, h: d.h } : n));
  };
  private onNodeRenamed = (e: Event) => {
    const d = (e as CustomEvent).detail;
    if (this.bound) {
      // In bound mode the label is the model element's name — rename it there, not on the derived
      // scene (which the next projection would overwrite, so the edit would never persist).
      const n = this.node(d.id);
      if (n && isInfrastructure(n.kind)) return this.flash(t('archi.diagram.derived'));
      if (n) this.emit('modux-command', { command: { kind: 'rename-element', type: this.modelType(n), id: d.id, name: d.name } });
      return;
    }
    this.commit();
    this.patchNodes((n) => (n.id === d.id ? { ...n, label: d.name } : n));
  };
  private onCollapseToggled = (e: Event) => {
    const id = (e as CustomEvent).detail.id; this.commit();
    this.patchNodes((n) => (n.id === id ? { ...n, collapsed: !n.collapsed } : n));
  };
  private removeElements(ids: string[], commit = true) {
    if (this.bound) {
      // A selected model relation is deleted from the model (its line has no other existence)…
      for (const id of ids) {
        if (!this.model || this.view.members.some((mem) => mem.id === id) || !id.includes(':')) continue;
        const undoes = lineRemoval(this.model, id);
        // some lines only follow from something else (a step, an address): say so instead of doing nothing
        if (undoes?.length) undoes.forEach((c) => this.cmd(c)); else this.flash(t('archi.toast.lineElsewhere'));
      }
      // …and an element, from the VIEW (it stays in the model), like Archi.
      const set = new Set(ids);
      const gone = this.view.members.filter((mem) => set.has(mem.id));
      const label = gone.length === 1 ? this.node(gone[0].id)?.label ?? gone[0].id : '';
      this.view = { members: this.view.members.filter((mem) => !set.has(mem.id)) };
      this.emit('view-changed', { view: this.view });
      if (gone.length === 1) this.flash(t('archi.toast.removedFromView', { element: label }));
      else if (gone.length) this.flash(t('archi.toast.removedManyFromView', { count: gone.length }));
      this.selectedId = null; this.selectedIds = [];
      return;
    }
    if (commit) this.commit();
    const set = new Set(ids);
    const gone = new Set(this.scene.nodes.filter((n) => set.has(n.id) || (n.parentId && set.has(n.parentId))).map((n) => n.id));
    const nodes = this.scene.nodes.filter((n) => !gone.has(n.id));
    const edges = this.scene.edges.filter((ed) => !set.has(ed.id) && !gone.has(ed.sourceId) && !gone.has(ed.targetId));
    this.scene = { ...this.scene, nodes, edges };
    if (this.selectedId && (set.has(this.selectedId) || gone.has(this.selectedId))) this.selectedId = null;
    this.selectedIds = this.selectedIds.filter((id) => !set.has(id) && !gone.has(id));
  }
  private onDeleteReq = (e: Event) => this.removeElements([(e as CustomEvent).detail.id]);
  private onDeleteSel = (e: Event) => this.removeElements(((e as CustomEvent).detail.items as { id: string }[]).map((i) => i.id));
  private deleteSelected() {
    const ids = this.selectedIds.length ? this.selectedIds : this.selectedId ? [this.selectedId] : [];
    if (ids.length) this.removeElements(ids);
  }

  private clipboard: { nodes: SceneNode[]; edges: SceneEdge[] } | null = null;
  private copy() {
    const ids = new Set(this.selectedIds.length ? this.selectedIds : this.selectedId ? [this.selectedId] : []);
    if (!ids.size) return;
    if (this.bound) {
      const items: ClipItem[] = [];
      for (const m of this.view.members) if (ids.has(m.id)) {
        const el = this.resolveElement(m.id);
        if (el) items.push({ id: m.id, kind: el.kind, label: el.label, x: m.x, y: m.y, w: m.w, h: m.h });
      }
      if (items.length) writeClip({ sourceView: this.vk, items });
      return;
    }
    const nodes = this.scene.nodes.filter((n) => ids.has(n.id));
    const edges = this.scene.edges.filter((e) => ids.has(e.sourceId) && ids.has(e.targetId));
    this.clipboard = structuredClone({ nodes, edges });
  }
  private paste() {
    if (this.bound) { this.pasteBound(); return; }
    if (!this.clipboard?.nodes.length) return;
    this.commit();
    const idMap = new Map<string, string>();
    this.clipboard.nodes.forEach((n) => idMap.set(n.id, `${n.kind}-${++this.seq}`));
    const newNodes = this.clipboard.nodes.map((n) => ({
      ...structuredClone(n), id: idMap.get(n.id)!, x: n.x + 24, y: n.y + 24,
      parentId: n.parentId && idMap.has(n.parentId) ? idMap.get(n.parentId) : undefined,
    }));
    const newEdges = this.clipboard.edges.map((e) => ({
      ...structuredClone(e), id: `edge-${++this.seq}`, sourceId: idMap.get(e.sourceId)!, targetId: idMap.get(e.targetId)!,
    }));
    this.scene = { ...this.scene, nodes: [...this.scene.nodes, ...newNodes], edges: [...this.scene.edges, ...newEdges] };
    this.selectedIds = newNodes.map((n) => n.id);
    this.selectedId = newNodes[0]?.id ?? null;
  }
  /**
   * Bound paste: same view ⇒ DUPLICATE (mint new elements of the same kind+name); other view ⇒ ADD
   * the same elements as members (their relations re-derive from the model since both ends are now
   * present). An element already in the target view is skipped rather than doubled.
   */
  private pasteBound() {
    const clip = readClip();
    if (!clip?.items?.length) return;
    const sameView = clip.sourceView === this.vk;
    const here = new Set(this.view.members.map((m) => m.id));
    const additions: ViewMembers['members'] = [];
    const stamp = Date.now();
    clip.items.forEach((it, i) => {
      if (sameView) {
        const build = BOUND_CREATE[it.kind];
        if (!build) return;                                     // kind can't be minted standalone
        const newId = `${it.kind}-${stamp}-${i}`;
        this.emit('modux-command', { command: build(newId, it.label) });
        additions.push({ id: newId, x: it.x + 24, y: it.y + 24, w: it.w, h: it.h });
      } else {
        if (here.has(it.id)) return;                            // already shown in this view
        if (this.resolveElement(it.id)) additions.push({ id: it.id, x: it.x, y: it.y, w: it.w, h: it.h });
      }
    });
    if (!additions.length) return;
    this.view = { members: [...this.view.members, ...additions] };
    this.emit('view-changed', { view: this.view });
    this.selectedIds = additions.map((a) => a.id);
    this.selectedId = additions[0]?.id ?? null;
  }

  private toggleTree() {
    this.treeMin = !this.treeMin;
    try { localStorage.setItem(TREE_MIN_KEY, this.treeMin ? '1' : ''); } catch { /* no storage: it lasts what the view does */ }
  }
  /** Whether what is selected has properties to show: the panel is only there when it does. */
  private get hasProps(): boolean {
    if (!this.selectedId) return false;
    if (this.bound) return this.catalogById().has(this.selectedId) || !!this.stored(this.selectedId);
    return !!this.selectedNode() || !!this.selectedEdge();
  }
  private get showsProps(): boolean { return this.hasProps && !this.docked; }
  /** The HLA whose panel has asked for the views; one just created is selected before the model has it. */
  private viewsReadFor?: string;
  private workshopShown?: string;
  protected updated() {
    const workshop = [...this.model?.workshops ?? [], ...this.model?.stories ?? []].find((w) => w.id === this.selectedId)?.id;
    if (workshop !== this.workshopShown) { this.workshopShown = workshop; if (workshop) this.emit('workshop-chosen', workshop); }
    const hla = this.model?.hlas?.find((h) => h.id === this.selectedId)?.id;
    if (hla !== this.viewsReadFor) { this.viewsReadFor = hla; if (hla) this.readViews(); }
    this.style.setProperty('--pal-w', (this.narrow ? Math.min(this.paletteWidth, 208) : this.paletteWidth) + 'px');
    this.style.setProperty('--tree-w', this.treeMin ? '30px' : this.narrow ? '204px' : '264px');
    const appeared = this.showsProps && this.hasAttribute('noprops');
    // something is being dragged: the canvas does not change its size under it
    if (appeared && this.pressing) { this.panelWaits = true; return; }
    this.toggleAttribute('noprops', !this.showsProps);
    if (appeared) this.revealSelected();
  }
  /** The panel takes its room from the canvas: do not let it cover what was just selected. */
  private revealSelected() {
    const reveal = () => requestAnimationFrame(() => { if (this.selectedId) this.canvasEl?.reveal(this.selectedId, 16, this.floating()); });
    // selecting starts with the button down, maybe a drag: moving the canvas then would drag the node
    if (this.pressing) window.addEventListener('pointerup', reveal, { once: true }); else reveal();
  }
  /** What floats over the drawing, for what is selected not to stay under it. */
  private floating(): DOMRect[] {
    return [this.renderRoot.querySelector('.legend'), this.canvasEl?.renderRoot.querySelector('.minimap')].flatMap((x) => (x ? [x.getBoundingClientRect()] : []));
  }
  private pressing = false;
  private panelWaits = false;
  private onPress = (e: PointerEvent) => {
    this.pressing = e.type === 'pointerdown';
    if (!this.pressing && this.panelWaits) { this.panelWaits = false; this.requestUpdate(); }
  };
  private startPaletteResize = (e: PointerEvent) => {
    e.preventDefault();
    const startX = e.clientX, startW = this.paletteWidth;
    const handle = e.currentTarget as HTMLElement; handle.classList.add('drag');
    const onMove = (ev: PointerEvent) => { this.paletteWidth = Math.max(170, Math.min(560, startW - (ev.clientX - startX))); };
    const onUp = () => { window.removeEventListener('pointermove', onMove); window.removeEventListener('pointerup', onUp); handle.classList.remove('drag'); };
    window.addEventListener('pointermove', onMove); window.addEventListener('pointerup', onUp);
  };

  /** What is on the canvas, as an image. Null when it is empty. */
  image(shows: Record<string, string>): Promise<string | null> { return viewImage(this.displayScene, this.displayedBends, shows); }
  /** The same as a page that is explored without modux. Null when it is empty. */
  async page(title: string): Promise<string | null> {
    const scene = this.displayScene, image = await viewImage(scene, this.displayedBends, {}, true);
    return image && viewPage(image, scene, {
      title, kindOf: (n) => catalogKindLabel(n.kind), lineOf: (e) => e.label || relLabel(e.kind), textOf: (id) => this.model?.descriptions?.[id],
      tours: this.model && this.store ? tours(this.model, this.store, new Set(scene.nodes.map((n) => n.id))) : [],
    });
  }
  private get canvasEl() { return this.renderRoot.querySelector('modux-canvas') as ModuxCanvas | null; }
  private onContextMenu = (e: MouseEvent) => {
    const id = this.canvasEl?.nodeIdAtClient(e.clientX, e.clientY);
    if (!id) { this.ctx = null; return; }
    e.preventDefault();
    this.select(id);
    this.ctx = { x: Math.min(e.clientX, innerWidth - 260), y: Math.min(e.clientY, innerHeight - 240), id, isEdge: false };
    this.confirming = null;
  };
  private ctxRename() {
    const id = this.ctx?.id; this.ctx = null; if (!id) return;
    this.select(id);
    const c = this.canvasEl; c?.focus();
    requestAnimationFrame(() => c?.dispatchEvent(new KeyboardEvent('keydown', { key: 'F2', bubbles: true, composed: true })));
  }
  /** What the element is related to in the model and this view does not show yet. */
  private missingRelated(id: string): { sources: string[]; targets: string[] } {
    if (!this.model) return { sources: [], targets: [] };
    const here = new Set(this.view.members.map((m) => m.id));
    const { sources, targets } = relatedTo(this.model, id);
    return { sources: sources.filter((x) => !here.has(x)), targets: targets.filter((x) => !here.has(x)) };
  }
  /** Brings them in as references: what leads to the element on its left, what it leads to on its right. */
  private ctxAddRelated() {
    const id = this.ctx?.id; this.ctx = null;
    const from = this.view.members.find((m) => m.id === id); if (!id || !from) return;
    const { sources, targets } = this.missingRelated(id);
    const members = [...this.view.members];
    const column = (ids: string[], side: -1 | 1) => {
      const GAP_X = 130, GAP_Y = 60;
      const boxes = ids.map((x) => ({ id: x, ...defaultSize(this.resolveElement(x)?.kind ?? '') }));
      let top = from.y - (boxes.reduce((sum, b) => sum + b.h, 0) + GAP_Y * (boxes.length - 1)) / 2;
      for (const { id: x, w, h } of boxes) {
        const at = { x: snapValue(from.x + side * ((from.w + w) / 2 + GAP_X)), y: snapValue(top + h / 2) };
        members.push({ id: x, x: at.x, y: freeInColumn({ ...at, w, h }, members), w, h });
        top += h + GAP_Y;
      }
    };
    column(sources, -1); column(targets, 1);
    this.view = { members };
    this.emit('view-changed', { view: this.view });
    this.selectedIds = [id, ...sources, ...targets]; this.selectedId = id;
    void this.showSelection();
  }
  /** Frames the selection when part of it fell outside the canvas; otherwise the view stays put. */
  private async showSelection() {
    await this.updateComplete;
    const c = this.canvasEl; if (!c) return;
    await c.updateComplete;
    const r = c.getBoundingClientRect();
    const a = c.sceneFromClient(r.left, r.top), b = c.sceneFromClient(r.right, r.bottom);
    const out = this.view.members.some((m) => this.selectedIds.includes(m.id)
      && (m.x - m.w / 2 < a.x || m.x + m.w / 2 > b.x || m.y - m.h / 2 < a.y || m.y + m.h / 2 > b.y));
    if (out) c.fit();
  }
  /** Opens the box to list its detail, or folds it back to the size it is dropped at. */
  private ctxToggleDetail() {
    const id = this.ctx?.id; this.ctx = null; if (!id || !this.model) return;
    const rows = detailRows(this.model, id);
    this.view = { members: this.view.members.map((m) => {
      if (m.id !== id) return m;
      const { open, ...rest } = m;
      if (!open) return { ...rest, ...openBox(m, rows), open: true };
      const { w, h } = defaultSize(this.resolveElement(id)?.kind ?? '');
      return { ...rest, ...resizeFromCorner(m, w, h) };
    }) };
    this.emit('view-changed', { view: this.view });
  }
  /** The context-menu entries that only make sense on a view of the model. */
  private renderModelContextItems(id: string) {
    if (!this.model) return nothing;
    const { sources, targets } = this.missingRelated(id);
    const count = sources.length + targets.length;
    const open = this.view.members.find((m) => m.id === id)?.open;
    return html`
      ${count ? html`<button class="mi" @click=${() => this.ctxAddRelated()}>${t('archi.context.addRelated', { count })}</button>` : nothing}
      ${open || detailRows(this.model, id).length ? html`<button class="mi" @click=${() => this.ctxToggleDetail()}>${t(open ? 'archi.context.hideDetail' : 'archi.context.showDetail')}</button>` : nothing}`;
  }
  /** Deleting for good is another thing: it is asked twice, and refused while something needs it. */
  private renderDeletion(id: string) {
    const name = this.node(id)?.label ?? '', users = this.holding(id);
    if (users.length) return html`<div class="mnote">${t('archi.context.cannotDelete', { users: users.slice(0, 3).join(', ') + (users.length > 3 ? '…' : '') })}</div>`;
    return this.confirming === id
      ? html`<button class="mi danger" data-confirm @click=${() => this.deleteFromModel(id)}>${t('archi.context.deleteSure', { name })}</button>`
      : html`<button class="mi danger" @click=${() => (this.confirming = id)}>${t('archi.context.deleteFromModel')}</button>`;
  }
  private ctxDelete() { const id = this.ctx?.id; this.ctx = null; if (id) this.removeElements([id]); }
  private ctxUnnest() { const id = this.ctx?.id; this.ctx = null; if (!id) return; this.commit(); this.setParentId(id, undefined); }

  /**
   * ARM (Automatic Relationship Management): a relation between a container and its
   * directly-nested child is implicit — the nesting already expresses it — so it's
   * hidden on the canvas while kept in the model (still listed in the Relations folder).
   */
  private get displayScene(): Scene {
    const nested = (e: SceneEdge) => {
      const s = this.node(e.sourceId), t = this.node(e.targetId);
      return !!s && !!t && (t.parentId === s.id || s.parentId === t.id);
    };
    const edges = this.scene.edges.filter((e) => !nested(e));
    return edges.length === this.scene.edges.length ? this.scene : { ...this.scene, edges };
  }

  /** What the walk through a flow is at, while it is followed on the drawing. */
  @state() private walked: string[] | null = null;
  private readonly walkOn = (ids: string[] | null) => { if (JSON.stringify(ids) !== JSON.stringify(this.walked)) this.walked = ids; };
  private get canvasScene(): Scene {
    const scene = this.displayScene;
    if (!this.walked) return scene;
    const lit = new Set(onDrawing(this.walked, new Set(scene.nodes.map((n) => n.id)), new Map([...this.catalogById()].map(([id, e]) => [id, e.ownerId]))));
    const holds = holders(scene.nodes), kept = new Set(lit);
    for (const id of lit) for (let at = holds.get(id); at; at = holds.get(at)) kept.add(at);
    return {
      nodes: scene.nodes.map((n) => (kept.has(n.id) ? n : { ...n, dim: true })),
      edges: scene.edges.map((e) => (lit.has(e.sourceId) && lit.has(e.targetId) ? e : { ...e, dim: true })),
    };
  }

  private onCanvasSelected(e: Event) {
    const d = (e as CustomEvent).detail;
    if (d?.elementType === 'node') {
      if (this.painter !== null && !d.dragging) { this.paintFill(d.id, this.painter); return; }
      this.select(d.id);
    } else if (d?.elementType === 'edge') { this.selectedId = d.id; this.selectedIds = []; this.ctx = null; }
  }
  /**
   * Format painter (Archi's): load the selected element's fill, then each click on another node
   * applies it. The colour itself is chosen in the Appearance tab.
   */
  private toggleFormatPainter() {
    if (this.painter !== null) { this.painter = null; return; }
    const n = this.selectedNode();
    if (!n?.fill) { this.flash(t('archi.toast.formatPainterNeedsSelection'), true); return; }
    this.painter = n.fill;
  }
  private paintFill(id: string, fill: string) {
    if (this.bound) {
      this.view = { members: this.view.members.map((m) => (m.id === id ? { ...m, fill } : m)) };
      this.emit('view-changed', { view: this.view });
      return;
    }
    this.commit();
    this.patchNodes((n) => (n.id === id ? { ...n, fill } : n));
  }

  private rename(name: string) {
    if (this.bound) {
      // the selection may be a catalog row not drawn in this view: its type comes from the catalog
      const id = this.selectedId, n = this.selectedNode();
      const type = n ? this.modelType(n) : id ? this.catalogById().get(id)?.renameType : undefined;
      if (id && type) this.emit('modux-command', { command: { kind: 'rename-element', type, id, name } });
      return;
    }
    const id = this.selectedId; if (!id) return;
    this.patchNodes((n) => (n.id === id ? { ...n, label: name } : n));
  }
  private setFill(v: string) {
    const id = this.selectedId; if (!id) return;
    if (this.bound) {
      // a colour is this view's presentation, kept in the view document — never the model
      this.view = { members: this.view.members.map((m) => (m.id === id ? { ...m, fill: v } : m)) };
      this.emit('view-changed', { view: this.view, mergeKey: `fill:${id}` });
      return;
    }
    this.patchNodes((n) => (n.id === id ? { ...n, fill: v } : n));
  }
  private selectedEdge() { return this.scene.edges.find((e) => e.id === this.selectedId) ?? null; }
  private setDoc(v: string) { const id = this.selectedId; if (id) this.patchMeta(id, { doc: v }); }
  private addProp() { const id = this.selectedId; if (id) this.patchMeta(id, { props: [...this.metaOf(id).props, { k: '', v: '' }] }); }
  private setProp(i: number, field: 'k' | 'v', v: string) {
    const id = this.selectedId; if (!id) return;
    this.patchMeta(id, { props: this.metaOf(id).props.map((p, j) => (j === i ? { ...p, [field]: v } : p)) });
  }
  private removeProp(i: number) {
    const id = this.selectedId; if (!id) return;
    this.patchMeta(id, { props: this.metaOf(id).props.filter((_, j) => j !== i) });
  }
  private renderPropsTable() {
    const id = this.selectedId; const m = id ? this.metaOf(id) : { props: [] };
    return html`<div class="proptable">
      ${m.props.map((p, i) => html`<div class="proprow">
        <input placeholder=${t('archi.props.keyPlaceholder')} .value=${p.k} @input=${(e: Event) => this.setProp(i, 'k', (e.target as HTMLInputElement).value)} />
        <input placeholder=${t('archi.props.valuePlaceholder')} .value=${p.v} @input=${(e: Event) => this.setProp(i, 'v', (e.target as HTMLInputElement).value)} />
        <button class="del" @click=${() => this.removeProp(i)}>✕</button></div>`)}
      <button class="addprop" @click=${() => this.addProp()}>${t('archi.props.addProperty')}</button></div>`;
  }
  private renderEdgeProps(edge: SceneEdge) {
    const s = this.node(edge.sourceId), tgt = this.node(edge.targetId), m = this.metaOf(edge.id);
    if (this.tab === 'properties') return this.renderPropsTable();
    if (this.tab === 'appearance')
      return html`<div class="form"><label>${t('archi.props.lineStyle')}</label><div class="ro">${(REL_NOTATION[edge.kind]?.dashed ? t('archi.props.lineDashed') : t('archi.props.lineSolid'))}</div>
        <label>${t('archi.props.color')}</label><div class="ro">${t('archi.props.archimateStroke')}</div></div>`;
    return html`<div class="form">
      <label>${t('archi.props.relation')}</label><div class="ro">${relLabel(edge.kind)}</div>
      <label>${t('archi.props.source')}</label><div class="ro">${s?.label ?? '—'}</div>
      <label>${t('archi.props.target')}</label><div class="ro">${tgt?.label ?? '—'}</div>
      <label>${t('archi.props.documentation')}</label><textarea placeholder=${t('archi.props.relationDocPlaceholder')} .value=${m.doc} @input=${(e: Event) => this.setDoc((e.target as HTMLTextAreaElement).value)}></textarea></div>`;
  }

  // ---- canvas tool events --------------------------------------------------
  private onPlace = (e: Event) => {
    const d = (e as CustomEvent).detail as { nodeKind: string; w: number; h: number; x: number; y: number };
    const el = ELEMENT_TOOLS.find((x) => x.kind === d.nodeKind)
      ?? EXTRA_TOOLS.find((x) => x.kind === d.nodeKind)
      ?? { kind: d.nodeKind, defaultName: d.nodeKind, layer: 'domain', w: d.w, h: d.h } as ElementTool;
    this.commit();
    this.dropHint = null;
    this.addNodeAt(el, d.x, d.y);
    if (!this.sticky) this.tool = { kind: 'select' };
  };
  /** After a relation is established, cancelled or rejected, go back to the selection tool (unless sticky). */
  private afterConnect() { if (!this.sticky) this.tool = { kind: 'select' }; }
  private onCommitted = (e: Event) => {
    const d = (e as CustomEvent).detail as { sourceId: string; targetId: string; rel: string | null; x: number; y: number };
    const src = this.node(d.sourceId)!, tgt = this.node(d.targetId)!;
    if (this.bound) {
      const S = src.kind, T = tgt.kind;
      if (isInfrastructure(S) || isInfrastructure(T)) {
        this.afterConnect();
        return this.flash(t('archi.diagram.derived'));
      }
      const cmd = (command: unknown) => this.emit('modux-command', { command });
      // A relation armed in the palette is that ArchiMate relation, as drawn — documentation that
      // relates anything to anything the ArchiMate matrix allows.
      if (d.rel) {
        const dir = archiDirection(d.rel, S, T);
        if (!dir) this.flash(t('archi.toast.relationNotValid', { relation: relLabel(d.rel), source: src.label, target: tgt.label }), true);
        else this.addArchimateRelation(d.rel, dir === 'forward' ? src : tgt, dir === 'forward' ? tgt : src);
        this.afterConnect();
        return;
      }
      const agg = S === 'aggregate' ? src : T === 'aggregate' ? tgt : null;
      const mem = ['entity', 'value-object'].includes(S) ? src : ['entity', 'value-object'].includes(T) ? tgt : null;
      if (S === 'component' && T === 'component') cmd({ kind: 'add-relation', sourceId: src.id, targetId: tgt.id, type: 'CUSTOMER_SUPPLIER' });
      else if (S === 'scheduler' && (T === 'usecase' || T === 'policy')) {
        cmd({ kind: 'set-scheduled-trigger-target', id: src.id, targetUseCaseId: tgt.id });
        this.flash(t('archi.toast.triggers', { source: src.label, target: tgt.label }));
      }
      else if (agg && mem) cmd({ kind: mem.kind === 'entity' ? 'set-entity-aggregate' : 'set-value-object-aggregate', id: mem.id, aggregateId: agg.id });
      else {
        // Everything else means what the editor's gesture vocabulary says it means — the same
        // rules the classic canvas applies (CRUD API, use case → aggregate, emissions, flows…).
        // Past modux's own meanings, any ArchiMate relation the matrix allows: what has no meaning
        // for the generator can still be documented, so any system can be described.
        const typed = this.meanings(src, tgt);
        const options = typed.length === 1 ? typed : [...typed, ...this.archimateConnectOptions(src, tgt)];
        if (!options.length) this.flash(t('archi.toast.cannotConnect', { source: src.label, target: tgt.label }), true);
        else if (options.length === 1) this.applyConnect(options[0], src, tgt);
        else { this.connectMenu = { x: Math.min(d.x, innerWidth - 340), y: Math.max(8, Math.min(d.y, innerHeight - 60 - options.length * 46)), src, tgt, options }; void this.focusMenu(); return; }
      }
      this.afterConnect();
      return;
    }
    if (d.rel === null) {
      const opts = validRelations(src.kind, tgt.kind);
      if (!opts.length) { this.flash(t('archi.toast.noValidRelation', { source: src.label, target: tgt.label }), true); this.afterConnect(); return; }
      this.menu = { x: d.x, y: d.y, src, tgt, opts }; // pending pick — reset on pickFromMenu
    } else {
      const dir = canDraw(d.rel, src.kind, tgt.kind);
      if (dir) { this.commit(); this.addEdge(d.rel, dir === 'forward' ? src : tgt, dir === 'forward' ? tgt : src); }
      this.afterConnect();
    }
  };
  /** What modux itself understands by the line, and what each meaning does: it is asked twice, once only to read the commands. */
  private meanings(src: SceneNode, tgt: SceneNode): ConnectOption[] {
    const ask = (run: (c: ModuxCommand) => void, host: GestureHost) => [...viewConnections(this.model!, src, tgt, run), ...connectionOptions(host, src.id, tgt.id)] as ConnectOption[];
    let said: ModuxCommand[] = [];
    const dry = ask((c) => said.push(c), this.gestureHost((c) => said.push(c as ModuxCommand)));
    const notice = this.gestureNotice;
    const effects = dry.map((o) => { said = []; try { o.apply(); } catch { return undefined; } return effectOf(said); });
    this.gestureNotice = notice;
    return ask((c) => this.cmdHere(c, [src.id, tgt.id]), this.gestureHost()).map((o, i) => ({ ...o, effect: effects[i] }));
  }
  private onRejected = (e: Event) => {
    const d = (e as CustomEvent).detail as { sourceId: string; targetId: string; rel: string };
    const src = this.node(d.sourceId), tgt = this.node(d.targetId);
    this.flash(t('archi.toast.relationNotValid', { relation: relLabel(d.rel), source: src?.label, target: tgt?.label }), true);
    this.afterConnect();
  };
  private onConnectEmpty = (e: Event) => {
    const d = (e as CustomEvent).detail as { sourceId: string; x: number; y: number; sceneX: number; sceneY: number };
    const src = this.node(d.sourceId); if (!src) return;
    if (this.bound && isInfrastructure(src.kind)) return this.flash(t('archi.diagram.derived'));
    this.createMenu = { x: d.x, y: d.y, src, sx: d.sceneX, sy: d.sceneY };
  };

  private addNodeAt(el: ElementTool, x: number, y: number): SceneNode {
    if (this.bound) {
      // an id becomes a file name: an ArchiMate kind (`am:Node`) mints `node-…`, no colon
      const id = `${(conceptOfKind(el.kind) ?? el.kind).replace(/([a-z])([A-Z])/g, '$1-$2').toLowerCase()}-${Date.now()}`;
      // the default name follows the UI language (the user renames it anyway)
      const name = toolLabel(el);
      const concept = conceptOfKind(el.kind);
      const nest = BOUND_NEST[el.kind];
      // the smallest one: a step inside a decision, not the operation around both
      const parent = nest && this.scene.nodes.filter((n) => nest.in.includes(n.kind) && (n.kind !== 'operation-step' || holdsSteps(this.model!, n.id)) && Math.abs(x - n.x) <= n.w / 2 + 8 && Math.abs(y - n.y) <= n.h / 2 + 8)
        .sort((a, b) => a.w * a.h - b.w * b.h)[0];
      // an API operation cannot wait for its API; an invariant or an operation can
      if (!parent && nest && !BOUND_CREATE[el.kind]) {
        this.flash(el.kind === 'api-operation' ? t('archi.toast.dropOperationOnApi') : el.kind === 'workflow-step' ? t('archi.toast.dropStepOnWorkflow') : el.kind === 'query-operation' ? t('archi.toast.dropQueryOnService') : t('archi.toast.dropInside', { element: name }), true);
        return { id, label: name, kind: el.kind, symbol: el.kind, x, y, w: el.w, h: el.h } as SceneNode;
      }
      if (nest && parent) {
        this.emit('modux-command', { command: nest.add(id, name, parent.id) });
        const wanted = { x: parent.x, y: parent.y + parent.h / 2 + el.h / 2 + 30, w: el.w, h: el.h };
        // containers are around it, not in its way
        let at = nest.inside ? { x, y } : { x: wanted.x, y: freeInColumn(wanted, this.scene.nodes.filter((n) => !n.container), 10) };
        let w = el.w, members = this.view.members;
        if (nest.stacked) {
          const box = members.find((mem) => mem.id === parent.id) ?? parent, top = box.y - box.h / 2;
          const holds = members.filter((mem) => mem.id !== parent.id && mem.h < box.h && Math.abs(mem.x - box.x) < box.w / 2 && Math.abs(mem.y - box.y) < box.h / 2);
          const y0 = Math.max(top + 34, ...holds.map((mem) => mem.y + mem.h / 2 + 4)), h = Math.max(box.h, y0 + el.h + 8 - top);
          w = box.w - 16;
          at = { x: box.x, y: y0 + el.h / 2 };
          // its top edge stays where it was, and so for whatever it is inside of; what was below moves down
          const around = new Map(catalogEntries(this.model!).map((e) => [e.id, e.ownerId]));
          const grow = (id: string, by: number) => {
            const grown = members.find((mem) => mem.id === id);
            if (!grown || by <= 0) return;
            const bottom = grown.y + grown.h / 2, holder = members.find((mem) => mem.id === around.get(id));
            const inside = holder && around.has(id) && Math.abs(grown.x - holder.x) < holder.w / 2 && Math.abs(grown.y - holder.y) < holder.h / 2 && BOUND_NEST[this.catalogById().get(id)?.kind ?? '']?.stacked;
            members = members.map((mem) => (mem.id === id ? { ...mem, h: mem.h + by, y: mem.y + by / 2 }
              : inside && mem.id !== holder.id && mem.y - mem.h / 2 >= bottom - 1 && mem.y < holder.y + holder.h / 2 && Math.abs(mem.x - holder.x) < holder.w / 2 ? { ...mem, y: mem.y + by } : mem));
            if (inside) grow(holder.id, by);
          };
          grow(parent.id, h - box.h);
        }
        this.view = { members: [...members, { id, ...at, w, h: el.h }] };
        this.emit('view-changed', { view: this.view });
        this.pendingKinds.set(id, el.kind);
        this.select(id);
        return { id, label: name, kind: el.kind, symbol: el.kind, ...at, w, h: el.h } as SceneNode;
      }
      const inContext = BOUND_CREATE_IN_CONTEXT[el.kind];
      const owner = inContext ? this.contextAt(x, y) : undefined;
      if (inContext && !owner) {
        this.flash(t('archi.toast.needsContext', { element: toolLabel(el) }), true);
        return { id, label: name, kind: el.kind, symbol: el.kind, x, y, w: el.w, h: el.h } as SceneNode;
      }
      const build: ((bid: string, bname: string) => Record<string, unknown>) | undefined = inContext
        ? (bid, bname) => inContext(bid, bname, owner!.id)
        : BOUND_CREATE[el.kind]
        ?? (concept ? (bid: string, bname: string) => ({ kind: 'add-archimate-element', id: bid, name: bname, concept }) : undefined);
      if (build) {
        this.emit('modux-command', { command: build(id, name) });
        this.view = { members: [...this.view.members, { id, x, y, w: el.w, h: el.h }] };
        this.emit('view-changed', { view: this.view });
        this.pendingKinds.set(id, el.kind);
        // just minted: not in the projected model yet, so name it by what was dropped
        this.settle(id, name, true);
        this.select(id);
      } else {
        this.flash(t('archi.toast.cannotCreateStandalone', { element: toolLabel(el) }), true);
      }
      return { id, label: name, kind: el.kind, symbol: el.kind, x, y, w: el.w, h: el.h } as SceneNode;
    }
    const lay = LAYER[el.layer];
    const isGroup = el.kind === 'group';
    const n: SceneNode = {
      id: `${el.kind}-${++this.seq}`, label: toolLabel(el), kind: el.kind, symbol: ARCHIMATE_SYMBOL[el.kind] ?? el.kind,
      x, y, w: el.w, h: el.h,
      fill: el.kind === 'note' ? '#FEF9C3' : isGroup ? '#F8FAFC' : lay.fill, stroke: lay.stroke,
      ...(el.container ? { container: true, collapsible: true } : {}),
      ...(isGroup ? { dashed: true } : {}),
    };
    this.scene = { ...this.scene, nodes: [...this.scene.nodes, n] };
    this.select(n.id);
    return n;
  }

  private addEdge(rel: string, a: SceneNode, b: SceneNode) {
    if (this.bound) return; // SPIKE: relation editing is not wired to the model yet
    const note = REL_NOTATION[rel] ?? {};
    const edge = { id: `edge-${++this.seq}`, sourceId: a.id, targetId: b.id, kind: rel, label: relLabel(rel), ...note } as SceneEdge;
    this.scene = { ...this.scene, edges: [...this.scene.edges, edge] };
  }

  private pickFromMenu(o: RelOption) {
    if (!this.menu) return;
    const { src, tgt } = this.menu;
    this.commit();
    this.addEdge(o.type, o.reverse ? tgt : src, o.reverse ? src : tgt);
    this.menu = null;
    this.afterConnect();
  }

  private toggleCreateExpand(kind: string) { this.createExpand = this.createExpand === kind ? null : kind; }
  /** Cascade pick: create the new element at the drop point and (optionally) the chosen relation. */
  private pickCascade(el: ElementTool, o: RelOption | null) {
    if (!this.createMenu) return;
    const { src, sx, sy } = this.createMenu;
    this.commit();
    const n = this.addNodeAt(el, sx, sy);
    if (o) this.addEdge(o.type, o.reverse ? n : src, o.reverse ? src : n);
    this.createMenu = null; this.createExpand = null;
    this.afterConnect();
  }

  // ---- tree (Archi-style: folders by layer + a Relations folder) ----------
  private toggle(id: string) { const n = new Set(this.collapsed); n.has(id) ? n.delete(id) : n.add(id); this.collapsed = n; }

  private treeRow(n: SceneNode): TemplateResult {
    const sw = LAYER[kindLayer(n.kind)];
    return html`<div class="row child ${this.selectedIds.includes(n.id) || this.selectedId === n.id ? 'sel' : ''}"
         @click=${(e: MouseEvent) => (e.ctrlKey || e.metaKey ? this.toggleSel(n.id) : this.select(n.id))}>
      <span class="twisty"></span>
      <span class="swatch" style="background:${sw.fill};border-color:${sw.stroke}"></span>
      <span class="lbl">${n.label}</span></div>`;
  }

  private folder(key: string, label: string, rows: TemplateResult[], count: number | string): TemplateResult {
    const collapsed = this.collapsed.has('f:' + key);
    return html`
      <div class="row folder" @click=${() => this.toggle('f:' + key)}>
        <span class="twisty">${collapsed ? '▶' : '▼'}</span><span class="fic">▸</span>
        <span class="lbl">${label}</span><span class="count">${count}</span>
      </div>
      ${collapsed ? nothing : rows}`;
  }

  // Geometry changes replace the scene but keep the projected catalog intact.
  private catalogGroups?: {
    model: ModuxModel; store: ModelStore | null; lang: string;
    groups: Map<string, { label: string; rows: CatalogRow[] }>;
    search: ReturnType<typeof catalogSearch>;
  };

  private groups() {
    const model = this.model!, store = this.store, lang = language();
    const cache = this.catalogGroups;
    if (cache?.model === model && cache.store === store && cache.lang === lang) return cache;
    const groups = new Map<string, { label: string; rows: CatalogRow[] }>();
    const documents = (key: string, label: string, all: { name: string; id: string }[] = []) =>
      groups.set(key, { label, rows: all.map(x => ({ id: x.id, label: x.name, kind: label })) });
    documents('analyses', t('archi.tree.analyses'), model.functionalAnalyses);
    documents('hlas', t('archi.tree.hlas'), model.hlas);
    documents('workshops', t('archi.tree.workshops'), model.workshops);
    documents('stories', t('archi.tree.stories'), model.stories);
    for (const key of Object.keys(LAYER) as LayerKey[]) groups.set(key, { label: layerName(key), rows: [] });
    const codes = new Map(model.requirements?.map(r => [r.id, r.code]));
    const drawn = this.catalogById();
    for (const entry of drawn.values()) {
      const { id, label, kind, ownerId } = entry;
      groups.get(kindLayer(kind))!.rows.push({
        id, label, entry, kind: catalogKindLabel(kind), code: codes.get(id),
        owner: ownerId ? drawn.get(ownerId)?.label : undefined,
      });
    }
    for (const { rows } of groups.values()) rows.sort((a, b) => a.label.localeCompare(b.label));
    if (store) {
      const rows: CatalogRow[] = [];
      for (const x of everything(store)) {
        if (x.path.length || drawn.has(x.id) || ['archimateRelations', 'functionalAnalyses', 'hlas', 'workshops', 'stories'].includes(x.type)) continue;
        rows.push({ id: x.id, label: x.name, kind: typeLabel(x.def) });
      }
      rows.sort((a, b) => a.kind.localeCompare(b.kind) || a.label.localeCompare(b.label));
      groups.set('others', { label: t('archi.tree.others'), rows });
    }
    const search = catalogSearch([...groups.values()].flatMap(group => group.rows));
    return this.catalogGroups = { model, store, lang, groups, search };
  }

  private relationIndex?: { scene: Scene; lang: string; rows: CatalogRow[]; search: ReturnType<typeof catalogSearch> };
  private relations() {
    const scene = this.scene, lang = language();
    if (this.relationIndex?.scene === scene && this.relationIndex.lang === lang) return this.relationIndex;
    const nodes = new Map(scene.nodes.map(n => [n.id, n.label]));
    const rows: CatalogRow[] = [];
    for (const e of scene.edges) {
      if (!nodes.has(e.sourceId) || !nodes.has(e.targetId)) continue;
      const kind = relLabel(e.kind);
      const label = `${nodes.get(e.sourceId)} — ${kind} → ${nodes.get(e.targetId)}`;
      rows.push({ id: e.id, label, kind, relation: true });
    }
    return this.relationIndex = { scene, lang, rows, search: catalogSearch(rows) };
  }

  private openRow(row: CatalogRow) {
    if (row.relation) { this.selectedId = row.id; this.selectedIds = []; }
    else {
      this.hostShow(row.id);
      // A closed workshop can still be selected. A new selection is handled in updated().
      if (this.workshopShown === row.id) this.emit('workshop-chosen', row.id);
    }
  }

  private catalogLimits = new Map<string, number>();
  private renderCatalogTree(): TemplateResult {
    const here = new Set(this.view.members.map(m => m.id));
    const groups = [...this.groups().groups, ['rel', { label: t('archi.tree.relations'), rows: this.relations().rows }] as const];
    return html`${groups.map(([key, { label, rows }]) => {
      if (!rows.length && key !== 'rel') return nothing;
      const count = rows[0]?.entry ? `${rows.filter(x => here.has(x.id)).length}/${rows.length}` : rows.length;
      const batch = 120;
      const limit = this.catalogLimits.get(key) ?? batch;
      const page = this.collapsed.has('f:' + key) ? [] : rows.slice(0, limit);
      if (page.length && rows.length > limit && this.selectedId) {
        const selected = rows.find(row => row.id === this.selectedId);
        if (selected && !page.includes(selected)) page.push(selected);
      }
      const visible = page.map(row => row.entry
        ? this.catalogRow(row.entry, here.has(row.id))
        : html`<div class="row child ${this.selectedId === row.id ? 'sel' : ''}" data-id=${row.id}
            title=${row.label} @click=${() => this.openRow(row)}>
          <span class="twisty"></span>${row.relation ? html`<span class="rel-ic">╱</span>` : nothing}
          <span class="lbl">${row.label}</span>${key === 'others' ? html`<span class="kindtag">${row.kind}</span>` : nothing}</div>`);
      if (page.length && page.length < rows.length) {
        visible.push(html`<button class="catalog-more" @click=${() => {
          this.catalogLimits.set(key, limit + batch);
          this.requestUpdate();
        }}>${t('archi.tree.more', { remaining: rows.length - page.length })}</button>`);
      }
      return this.folder(key, label, visible, count);
    })}`;
  }

  @state() private cursor = -1;
  private matchCache?: { catalog: ReturnType<typeof catalogSearch>; relations: ReturnType<typeof catalogSearch>; query: string; results: CatalogRow[] };
  private searchResults() {
    const catalog = this.groups().search, relations = this.relations().search, query = this.treeQuery;
    const cache = this.matchCache;
    if (cache?.catalog !== catalog || cache.relations !== relations || cache.query !== query) {
      this.matchCache = { catalog, relations, query, results: [...catalog(query), ...relations(query)] };
    }
    return searchPage(this.matchCache!.results, this.cursor);
  }

  private updateSearch(value: string) {
    this.treeQuery = value;
    this.matchCache = undefined;
    this.cursor = -1;
    this.renderRoot.querySelector('.tree .body')?.scrollTo(0, 0);
  }

  private async moveCursor(index: number) {
    this.cursor = index;
    await this.updateComplete;
    this.renderRoot.querySelector('.tree [aria-selected=true]')?.scrollIntoView({ block: 'nearest' });
  }

  private searchKeys(e: KeyboardEvent) {
    if (!this.bound || e.isComposing || e.ctrlKey || e.altKey || e.metaKey || e.shiftKey || !this.treeQuery.trim()) return;
    const { rows, start, total, active } = this.searchResults();
    if (e.key === 'Escape') this.updateSearch('');
    else if (!total) return;
    else if (e.key === 'Enter') this.openRow(rows[Math.max(0, active - start)]);
    else if (e.key === 'ArrowDown') void this.moveCursor(Math.min(total - 1, active + 1));
    else if (e.key === 'ArrowUp') void this.moveCursor(active === -1 ? total - 1 : Math.max(0, active - 1));
    else if (e.key === 'PageDown') void this.moveCursor(Math.min(total - 1, start + SEARCH_PAGE));
    else if (e.key === 'PageUp') void this.moveCursor(Math.max(0, start - SEARCH_PAGE));
    else return;
    e.preventDefault();
    e.stopPropagation();
  }

  private renderMatches(matches: ReturnType<typeof searchPage>) {
    const { rows, active, total, start } = matches;
    const here = new Set(this.view.members.map(m => m.id));
    const move = (offset: number) => {
      this.renderRoot.querySelector<HTMLInputElement>('.tree .treesearch')?.focus();
      void this.moveCursor(start + offset);
    };
    return html`<div class="matchbar">
      <span role="status">${!total ? t('archi.tree.noMatches') :
        t('archi.tree.range', { first: start + 1, last: start + rows.length, total })}</span>
      ${total > SEARCH_PAGE ? html`
        <button aria-label=${t('archi.tree.previous')} ?disabled=${!start} @click=${() => move(-SEARCH_PAGE)}>‹</button>
        <button aria-label=${t('archi.tree.next')} ?disabled=${start + rows.length >= total} @click=${() => move(SEARCH_PAGE)}>›</button>` : nothing}
    </div>
    <div id="catalog-hint">${t('archi.tree.keys')}</div>
    <div class="body" id="catalog-results" role="listbox" aria-label=${t('archi.tree.catalog')}>
      ${rows.map((row, i) => {
        const { entry, label, kind, id } = row, index = start + i;
        const shown = here.has(id);
        const info = [kind, row.owner, row.code, id].filter(Boolean).join(' · ');
        return html`<div class="row match child ${this.selectedId === id ? 'sel' : ''}" role="option"
            id="match-${index}" aria-selected=${active === index} aria-posinset=${index + 1} aria-setsize=${total}
            data-id=${id} title=${entry && !shown ? t('archi.tree.addToViewHint', { name: label }) : label}
            @pointerdown=${(ev: PointerEvent) => {
              this.cursor = index;
              if (entry) this.beginCatalogDrag(entry, shown, ev);
            }}
            @click=${(ev: MouseEvent) => { if (!entry || !ev.detail) this.openRow(row); }}
            @dblclick=${() => { if (entry && !shown) this.addCatalogMember(entry); }}>
          <span class="lbl">${label}</span>
          <small>${info}</small>
          ${entry ? html`<small class="where">${t(shown ? 'archi.tree.inView' : 'archi.tree.outside')}</small>` : nothing}
        </div>`;
      })}
    </div>`;
  }

  /** Creates an element of any type of the model, also the ones the palette does not have. */
  private createAny = (e: Event) => {
    const select = e.target as HTMLSelectElement, type = select.value;
    select.value = '';
    if (!type) return;
    const name = typeLabel(rootDef(type)!), id = `${rawType(rootDef(type)!).toLowerCase().replace(/ /g, '-')}-${Date.now()}`;
    this.cmd({ kind: 'add-element', type, id, name });
    this.treeQuery = '';
    this.tab = ['functionalAnalyses', 'requirements', 'hlas', 'workshops', 'stories'].includes(type) ? 'main' : 'all';
    this.select(id);
  };
  @state() private arranging = false;
  @state() private diagramOpen = false;
  @state() private diagramQuery = '';
  @state() private diagramKinds = new Set<string>();

  @state() private favorite = new Set<string>();
  @state() private preferenceUnavailable = false;

  private rememberSelection() {
    try {
      const selection = [...this.diagramKinds];
      if (selection.length) localStorage.setItem(viewpointPreference, JSON.stringify(selection));
      else localStorage.removeItem(viewpointPreference);
      this.favorite = new Set(selection);
    } catch { this.preferenceUnavailable = true; }
  }

  private async openDiagram() {
    this.diagramQuery = '';
    this.diagramKinds = new Set();
    try { this.favorite = savedKinds(localStorage.getItem(viewpointPreference)); }
    catch { this.preferenceUnavailable = true; }
    this.diagramOpen = true;
    await this.updateComplete;
    this.renderRoot.querySelector<HTMLDialogElement>('#system-diagram')?.showModal();
  }

  private async browseViews() {
    this.viewFilter = '';
    this.viewError = '';
    this.views = null;
    this.viewingFiles = true;
    await this.updateComplete;
    this.renderRoot.querySelector<HTMLDialogElement>('#project-views')?.showModal();
    try { this.views = await this.loadViews!(); }
    catch { this.viewError = t('archi.views.failed'); }
  }

  private viewPicker() {
    if (!this.viewingFiles) return nothing;
    const close = () => this.renderRoot.querySelector<HTMLDialogElement>('#project-views')?.close();
    const query = this.viewFilter.trim().toLowerCase();
    const files = this.views?.filter((v) => (v.file + ' ' + v.name).toLowerCase().includes(query))
      .sort((a, b) => a.file.localeCompare(b.file));
    const create = async (e: SubmitEvent) => {
      e.preventDefault();
      const input = (e.currentTarget as HTMLFormElement).querySelector('input')!;
      if (!input.value.trim() || this.creatingView) return;
      this.creatingView = true;
      this.viewError = '';
      try { await this.createView!(input.value.trim()); input.value = ''; close(); }
      catch (error) { this.viewError = String(error); }
      finally { this.creatingView = false; }
    };
    return html`<dialog id="project-views" aria-labelledby="views-title" @close=${() => { this.viewingFiles = false; }}
        @keydown=${(e: KeyboardEvent) => e.stopPropagation()}>
      <header><h2 id="views-title">${t('archi.views.title')}</h2>
        <button @click=${close}>${t('archi.changes.close')}</button></header>
      <input type="search" autofocus aria-label=${t('archi.views.search')} placeholder=${t('archi.views.search')}
        .value=${this.viewFilter} @input=${(e: Event) => { this.viewFilter = (e.target as HTMLInputElement).value; }} />
      <div class="files">${files?.map((v) => html`<button data-view-file=${v.file}
        @click=${() => { close(); this.emit('view-chosen', { path: v.path }); }}>${v.name}<small>${v.file}</small></button>`)}
        ${files?.length || this.viewError ? nothing : html`<p>${files ? t('archi.views.empty') : t('archi.deployments.loading')}</p>`}
      </div>
      ${this.createView ? html`<form @submit=${create}><span>views/</span>
        <input required aria-label=${t('archi.views.name')} placeholder="sales/orders/01-af/Overview" />
        <button type="submit" ?disabled=${this.creatingView}>${t('archi.views.new')}</button></form>` : nothing}
      ${this.viewError ? html`<p role="alert">${this.viewError}</p>` : nothing}
    </dialog>`;
  }

  private diagramPicker() {
    if (!this.diagramOpen || !this.model) return nothing;
    const existing = new Set(this.view.members.map(m => m.id));
    const groups = diagramChoices(catalogEntries(this.model), existing, this.diagramQuery);
    const chosen = groups.flatMap(g => this.diagramKinds.has(g.kind) ? g.items : []);
    const close = () => this.renderRoot.querySelector<HTMLDialogElement>('#system-diagram')?.close();
    const add = async () => {
      if (this.arranging || !chosen.length) return;
      const model = this.model!, view = this.view;
      const picker = this.renderRoot.querySelector<HTMLDialogElement>('#system-diagram')!;
      this.arranging = true;
      // Only position the new boxes. Existing work and manually routed connections stay put.
      const nodes = chosen.map(({ id, kind, label }) => ({ id, kind, label, x: 0, y: 0, ...defaultSize(kind) }));
      const edges = viewEdges(model, new Map(nodes.map(n => [n.id, null])));
      const layout = await autoLayout({ nodes, edges }).catch(() => null);
      this.arranging = false;
      if (!picker.open || this.view !== view || this.model !== model) return;
      if (layout && nodes.every(n => layout.nodes[n.id])) {
        const left = view.members.length ? Math.min(...view.members.map(m => m.x - m.w / 2)) : 0;
        const top = view.members.length ? Math.max(...view.members.map(m => m.y + m.h / 2)) + 40 : 0;
        const added = nodes.map(({ id, w, h }) => ({
          id, w, h, x: snapValue(left + layout.nodes[id].x), y: snapValue(top + layout.nodes[id].y),
        }));
        this.view = { members: [...view.members, ...added] };
        this.emit('view-changed', { view: this.view });
      } else {
        this.hostDraw(chosen);
      }
      close();
      requestAnimationFrame(() => this.canvasEl?.fit());
    };
    return html`<dialog id="system-diagram" aria-labelledby="diagram-title"
        @keydown=${(e: KeyboardEvent) => e.stopPropagation()} @close=${() => { this.diagramOpen = false; }}>
      <h2 id="diagram-title">${t('archi.diagram.title')}</h2>
      <p>${t('archi.diagram.help')}</p>
      <div class="presets" ?inert=${this.arranging}>
        ${(Object.keys(viewpoints) as (keyof typeof viewpoints)[]).map(key => html`
          <button data-viewpoint=${key} @click=${() => { this.diagramKinds = new Set<string>(viewpoints[key]); }}>
            ${t(`archi.diagram.${key}`)}
          </button>`)}
        ${this.favorite.size ? html`<button data-viewpoint="favorite" @click=${() => { this.diagramKinds = new Set(this.favorite); }}>${t('archi.diagram.favorite')}</button>` : nothing}
        <button data-viewpoint="clear" @click=${() => { this.diagramKinds = new Set(); }}>${t('archi.diagram.clear')}</button>
      </div>
      <input type="search" ?disabled=${this.arranging} autofocus placeholder=${t('archi.diagram.filter')} aria-label=${t('archi.diagram.filter')}
        .value=${this.diagramQuery} @input=${(e: Event) => { this.diagramQuery = (e.target as HTMLInputElement).value; }} />
      <div class="choices" ?inert=${this.arranging}>
        ${groups.length ? groups.map(({ kind, items }) => html`
          <label title=${items.slice(0, 10).map(i => i.label).join(', ')}>
            <input type="checkbox" .value=${kind} .checked=${this.diagramKinds.has(kind)}
              @change=${(e: Event) => {
                const next = new Set(this.diagramKinds);
                if ((e.target as HTMLInputElement).checked) next.add(kind);
                else next.delete(kind);
                this.diagramKinds = next;
              }} />
            ${catalogKindLabel(kind)} <small>${items.length}</small>
          </label>`) : html`<p>${t('archi.diagram.empty')}</p>`}
      </div>
      <footer>
        ${this.preferenceUnavailable ? nothing : html`<button data-remember style="margin-right:auto"
          ?disabled=${!this.favorite.size && !this.diagramKinds.size} @click=${this.rememberSelection}>
          ${t(this.diagramKinds.size ? 'archi.diagram.remember' : 'archi.diagram.forget')}</button>`}
        <button @click=${close}>${t('archi.diagram.cancel')}</button>
        <button data-add-diagram ?disabled=${!chosen.length || this.arranging} @click=${add}>${t('archi.diagram.add', { count: chosen.length })}</button>
      </footer>
    </dialog>`;
  }

  private catalogRow(e: CatalogEntry, inView: boolean): TemplateResult {
    const sw = LAYER[kindLayer(e.kind)];
    const sel = this.selectedIds.includes(e.id) || this.selectedId === e.id;
    return html`<div class="row child ${inView ? '' : 'absent'} ${sel ? 'sel' : ''}" data-id=${e.id}
         title=${inView ? e.label : t('archi.tree.addToViewHint', { name: e.label })}
         @pointerdown=${(ev: PointerEvent) => this.beginCatalogDrag(e, inView, ev)}
         @dblclick=${() => { if (!inView) this.addCatalogMember(e); }}>
      <span class="twisty"></span>
      <span class="swatch" style="background:${sw.fill};border-color:${sw.stroke}"></span>
      <span class="lbl">${e.label}</span><span class="kindtag">${catalogKindLabel(e.kind)}</span>
      ${inView ? nothing : html`<span class="out" title=${t('archi.tree.notInView')}>${t('archi.tree.out')}</span><span class="add">+</span>`}</div>`;
  }
  /** Pointer-based, like the palette drag — native DnD hangs inside JCEF. */
  private beginCatalogDrag(entry: CatalogEntry, inView: boolean, e: PointerEvent) {
    if (e.button !== 0) return;
    if (inView) {
      if (e.ctrlKey || e.metaKey) this.toggleSel(entry.id); else this.hostShow(entry.id);
      return;
    }
    e.preventDefault();
    this._catalogDrag = { entry, x: e.clientX, y: e.clientY, startX: e.clientX, startY: e.clientY, moved: false };
    window.addEventListener('pointermove', this.onCatalogDragMove);
    window.addEventListener('pointerup', this.onCatalogDragUp);
  }
  private onCatalogDragMove = (e: PointerEvent) => {
    const d = this._catalogDrag; if (!d) return;
    const moved = d.moved || Math.hypot(e.clientX - d.startX, e.clientY - d.startY) > 5;
    this._catalogDrag = { ...d, x: e.clientX, y: e.clientY, moved };
    if (moved) this.hintUnder(this.dropped(d.entry.kind, d.entry.id), e);
  };
  private onCatalogDragUp = (e: PointerEvent) => {
    window.removeEventListener('pointermove', this.onCatalogDragMove);
    window.removeEventListener('pointerup', this.onCatalogDragUp);
    const d = this._catalogDrag; this._catalogDrag = null; this.dropHint = null;
    if (!d) return;
    // A tap on an absent row selects it — the properties panel then shows THAT element. Doing
    // nothing left the previous selection in the panel, and typing renamed the wrong thing.
    if (!d.moved) { this.select(d.entry.id); return; }
    const c = this.canvasEl; if (!c) return;
    const r = c.getBoundingClientRect();
    if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) return;
    const p = c.sceneFromClient(e.clientX, e.clientY);
    this.addCatalogMember(d.entry, p.x, p.y);
  };
  /**
   * Adds an existing catalog element to this view — a reference, nothing is minted. With a drop
   * point it lands there (and joins the context it was dropped in); without one, at the first free
   * spot around the centre of what is visible.
   */
  private addCatalogMember(entry: CatalogEntry, x?: number, y?: number) {
    if (this.view.members.some((m) => m.id === entry.id)) return;
    const { w, h } = defaultSize(entry.kind);
    const dropped = x !== undefined && y !== undefined;
    if (!dropped) {
      const c = this.canvasEl, r = c?.getBoundingClientRect();
      const centre = c && r ? c.sceneFromClient(r.left + r.width / 2, r.top + r.height / 2) : { x: 0, y: 0 };
      ({ x, y } = this.freeSpot(snapValue(centre.x), snapValue(centre.y), w, h));
    }
    // member x/y are the box's CENTRE, as everywhere on the canvas
    const at = { x: snapValue(x!), y: snapValue(y!) };
    this.view = { members: [...this.view.members, { id: entry.id, ...at, w, h }] };
    this.emit('view-changed', { view: this.view });
    if (dropped) this.settle(entry.id, undefined, true);
    this.select(entry.id);
  }

  private renderTree(): TemplateResult {
    if (this.bound) return this.renderCatalogTree();
    const q = this.treeQuery.trim().toLowerCase();
    const layers = Object.keys(LAYER) as LayerKey[];
    return html`
      ${layers.map((fk) => {
        const nodes = this.scene.nodes
          .filter((n) => kindLayer(n.kind) === fk && !['junction', 'note', 'group'].includes(n.kind))
          .filter((n) => !q || n.label.toLowerCase().includes(q))
          .sort((a, b) => a.label.localeCompare(b.label));
        if (!nodes.length) return nothing;
        return this.folder(fk, layerName(fk), nodes.map((n) => this.treeRow(n)), nodes.length);
      })}
      ${this.renderTreeRelations(q)}`;
  }

  private renderTreeRelations(q: string) {
    const edges = this.scene.edges
      .map((e) => ({ e, s: this.node(e.sourceId), t: this.node(e.targetId) }))
      .filter(({ s, t }) => s && t)
      .map(({ e, s, t: tgt }) => ({ e, text: `${s!.label} — ${relLabel(e.kind)} → ${tgt!.label}` }))
      .filter(({ text }) => !q || text.toLowerCase().includes(q));
    if (q && !edges.length) return nothing;
    const rows = edges.map(({ e, text }) => html`<div class="row child ${this.selectedId === e.id ? 'sel' : ''}"
        @click=${() => { this.selectedId = e.id; this.selectedIds = []; }}>
      <span class="twisty"></span><span class="rel-ic">╱</span><span class="lbl">${text}</span></div>`);
    return this.folder('rel', t('archi.tree.relations'), rows, edges.length);
  }

  // ---- palette -------------------------------------------------------------
  /** ArchiMate type icon for a node kind — the same glyph the canvas draws. */
  private elIcon(kind: string) {
    if (kind === 'junction') return svg`<svg class="pico" viewBox="0 0 12 12" width="17" height="17"><circle cx="6" cy="6" r="3.2" fill="#475569"/></svg>`;
    const glyph = SYMBOLS[ARCHIMATE_SYMBOL[kind] ?? kind];
    return glyph
      ? svg`<svg class="pico" viewBox="0 0 12 12" width="17" height="17"><g fill="none" stroke="#475569" stroke-width="1" stroke-linejoin="round" stroke-linecap="round">${glyph}</g></svg>`
      : svg`<svg class="pico" width="17" height="17"></svg>`;
  }
  /** ArchiMate relationship notation preview: the line plus its start/end decorations. */
  private relPreview(rel: string) {
    const n = REL_NOTATION[rel] ?? {};
    const s = '#475569';
    const dash = n.dashArray ?? (n.dashed ? '4 3' : '');
    const x1 = n.markerStart ? 11 : 4, x2 = n.markerEnd ? 33 : 40;
    const startM = n.markerStart === 'diamond' ? svg`<path d="M3 7 L7 4 L11 7 L7 10 Z" fill=${s}/>`
      : n.markerStart === 'diamond-hollow' ? svg`<path d="M3 7 L7 4 L11 7 L7 10 Z" fill="#fff" stroke=${s} stroke-width="1"/>`
      : n.markerStart === 'ball' ? svg`<circle cx="4" cy="7" r="2.3" fill=${s}/>` : svg``;
    const endM = n.markerEnd === 'arrow' ? svg`<path d="M33 3.5 L41 7 L33 10.5 Z" fill=${s}/>`
      : n.markerEnd === 'open-arrow' ? svg`<path d="M34 3.5 L41 7 L34 10.5" fill="none" stroke=${s} stroke-width="1.4"/>`
      : n.markerEnd === 'hollow-triangle' ? svg`<path d="M33 3.5 L41 7 L33 10.5 Z" fill="#fff" stroke=${s} stroke-width="1.2"/>` : svg``;
    return svg`<svg class="prel" viewBox="0 0 44 14" width="44" height="14">
      <line x1=${x1} y1="7" x2=${x2} y2="7" stroke=${s} stroke-width="1.4" stroke-dasharray=${dash}/>
      ${startM}${endM}</svg>`;
  }
  /** A collapsible palette section (click the header to fold), like Archi's palette. */
  private jumpToPalette(section: string) {
    const body = this.renderRoot.querySelector<HTMLElement>('.palette .body');
    const heading = body?.querySelector<HTMLElement>(`[data-section="${section}"]`);
    if (!body || !heading) return;
    body.scrollTop += heading.getBoundingClientRect().top - body.getBoundingClientRect().top;
    heading.focus({ preventScroll: true });
  }
  // Preserve the host IDE's shortcuts. Within the palette, arrows follow the visible
  // results in reading order, independent of wrapping and the current panel width.
  private paletteKeys(e: KeyboardEvent) {
    if (e.isComposing || e.ctrlKey || e.metaKey || e.altKey) return;
    const panel = e.currentTarget as HTMLElement;
    const search = panel.querySelector('input')!;
    const items = Array.from(panel.querySelectorAll<HTMLButtonElement>('.pitem'));
    const target = e.target as HTMLElement;
    if (e.key === 'Escape' && this.paletteQuery) {
      this.paletteQuery = '';
      panel.querySelector('.body')?.scrollTo(0, 0);
      search.focus();
    } else if (target === search && e.key === 'Enter' && items.length === 1) {
      items[0].focus();
      items[0].click();
    } else if ((e.key === 'ArrowDown' || e.key === 'ArrowUp') && items.length) {
      const current = items.findIndex(item => item === target);
      if (current < 0 && target !== search) return;
      const next = current < 0 && e.key === 'ArrowUp' ? items.length - 1 : current + (e.key === 'ArrowDown' ? 1 : -1);
      (items[next] ?? search).focus();
    } else return;
    e.preventDefault();
    e.stopPropagation();
  }
  private palGroup(key: string, label: string, body: unknown, extra = '') {
    const lined = !!this.paletteQuery.trim() && key !== 'rel';
    // a search looks inside the folded groups too
    const collapsed = !this.paletteQuery.trim() && this.collapsed.has('pal:' + key);
    return html`
      <button type="button" class="pgroup pfold" data-section=${key} aria-expanded=${!collapsed} @click=${() => this.toggle('pal:' + key)}>
        <span class="ptw">${collapsed ? '▶' : '▼'}</span>${label}${extra ? html`<span class="pnote">${extra}</span>` : nothing}
      </button>
      ${collapsed ? nothing : html`<div class="pgrid ${lined ? 'lined' : ''}">${body}</div>`}`;
  }
  private elItem(el: ElementTool, lined = false) {
    const on = this.tool.kind === 'place' && this.tool.el.kind === el.kind;
    // Pointer-based drag, NOT the HTML5 draggable API: native drag-and-drop hangs inside JCEF
    // (the drag grabs the pointer and never releases, freezing the view). A tap arms the place
    // tool (click-on-canvas to drop); a real drag drops the element where the pointer is released.
    const label = toolLabel(el);
    const about = toolAbout(el.kind) ?? (conceptOfKind(el.kind) ? t('archi.palette.onlyDrawn', { layer: t(PALETTE_GROUP_KEY[el.group]) }) : '');
    return html`<button type="button" aria-pressed=${on} class="pitem ${on ? 'on' : ''}" data-kind=${el.kind} title=${about ? `${label}: ${about}` : label}
      @click=${(e: MouseEvent) => { if (!e.detail) { if (this.selectedId) this.placeByKeyboard(el); else this.pickTool({ kind: 'place', el }, e); } }}
      @pointerdown=${(e: PointerEvent) => this.beginPaletteDrag(el, e)}>${this.elIcon(el.kind === 'group' ? 'area' : el.kind)}<span class="lbl">${label}</span>${lined && about ? html`<small>${about}</small>` : nothing}</button>`;
  }
  /** What usually comes next where one is: first of all, and the rest stays where it was. */
  private renderNextPieces() {
    if (!this.bound) return nothing;
    const kindOf = (id?: string | null) => (id ? this.catalogById().get(id)?.kind : undefined);
    const { at, kinds } = nextPieces(kindOf(this.selectedId), kindOf(subjectOf(this.model!, this.viewId)), this.scene.nodes.map((n) => n.kind));
    const tools = kinds.flatMap((k) => ELEMENT_TOOLS.find((x) => x.kind === k) ?? []);
    return html`<div class="next"><div class="pgroup">${at ? t('archi.palette.nextIn', { kind: catalogKindLabel(at) }) : t('archi.palette.nextOutside')}</div>
      <div class="pgrid">${tools.map((el) => this.elItem(el))}</div></div>`;
  }
  private beginPaletteDrag(el: ElementTool, e: PointerEvent) {
    if (e.button !== 0) return;
    e.preventDefault();
    this._paletteDrag = { el, x: e.clientX, y: e.clientY, startX: e.clientX, startY: e.clientY, moved: false };
    window.addEventListener('pointermove', this.onPaletteDragMove);
    window.addEventListener('pointerup', this.onPaletteDragUp);
  }
  private onPaletteDragMove = (e: PointerEvent) => {
    const d = this._paletteDrag; if (!d) return;
    const moved = d.moved || Math.hypot(e.clientX - d.startX, e.clientY - d.startY) > 5;
    this._paletteDrag = { ...d, x: e.clientX, y: e.clientY, moved };
    if (moved) this.hintUnder(this.dropped(d.el.kind), e);
  };
  private onPaletteDragUp = (e: PointerEvent) => {
    window.removeEventListener('pointermove', this.onPaletteDragMove);
    window.removeEventListener('pointerup', this.onPaletteDragUp);
    const d = this._paletteDrag; this._paletteDrag = null; this.dropHint = null;
    if (!d) return;
    if (!d.moved) { this.pickTool({ kind: 'place', el: d.el }, e); return; } // a tap: arm the place tool
    const c = this.canvasEl; if (!c) return;                                 // a drag: drop on the canvas
    const r = c.getBoundingClientRect();
    if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) return;
    const p = c.sceneFromClient(e.clientX, e.clientY);
    if (!this.bound) this.commit();
    const n = this.addNodeAt(d.el, snapValue(p.x), snapValue(p.y));
    if (!this.bound) this.maybeNest(n.id);
  };
  /** What the palette offers to build with: over a real model, only what can actually be created on its own. */
  private paletteTools(): ElementTool[] {
    return ELEMENT_TOOLS.filter((el) => !conceptOfKind(el.kind)
      && (!this.bound || !!BOUND_NEST[el.kind] || !!BOUND_CREATE[el.kind] || !!BOUND_CREATE_IN_CONTEXT[el.kind]));
  }
  private renderPalette() {
    const magicOn = this.tool.kind === 'connect' && this.tool.rel === null;
    const q = plain(this.paletteQuery.trim());
    // by its name or its group's: «dominio» lists the whole domain
    const matches = (label: string, group: string) => plain(label).includes(q) || plain(group).includes(q);
    const relGroup = t('archi.palette.relations'), extrasGroup = t(PALETTE_GROUP_KEY.extras);
    const rels = REL_TYPES.filter((rel) => matches(relLabel(rel), relGroup));
    const elements = (tools: ElementTool[], group: string) => tools.filter((el) => matches(toolLabel(el), group));
    const groupsOf = (gs: readonly (typeof ELEMENT_GROUPS)[number][], tools: ElementTool[]) => gs.map((g) => ({ g, label: t(PALETTE_GROUP_KEY[g]) }))
      .map(({ g, label }) => ({ g, label, items: elements(tools.filter((el) => el.group === g), label) }))
      .filter((x) => x.items.length);
    const build = groupsOf(BUILD_GROUPS, this.paletteTools());
    const isCommon = (el: ElementTool) => COMMON_CONCEPTS.has(conceptOfKind(el.kind) ?? '');
    const common = elements([...EXTRA_TOOLS, ...ELEMENT_TOOLS.filter(isCommon)], extrasGroup);
    // a search lists each concept once: the usual ones are already above
    const documents = groupsOf(DOCUMENT_GROUPS, ELEMENT_TOOLS.filter((el) => !q || !common.includes(el)));
    if (q && !rels.length && !build.length && !common.length && !documents.length)
      return html`<div class="pempty">${t('archi.palette.noMatches', { query: this.paletteQuery.trim() })}</div>`;
    return html`
      ${q ? nothing : html`${this.renderNextPieces()}
      <div class="pgroup">${t('archi.palette.tools')}</div>
      <div class="pgrid">
        <button type="button" aria-pressed=${this.tool.kind === 'select'} class="pitem ${this.tool.kind === 'select' ? 'on' : ''}" @click=${() => this.resetTool()}><span class="sw" style="background:#94a3b8"></span><span class="lbl">${t('archi.tool.select')}</span></button>
        <button type="button" aria-pressed=${magicOn} class="pitem ${magicOn ? 'on' : ''}" @click=${(e: MouseEvent) => this.pickTool({ kind: 'connect', rel: null }, e)}><span class="sw" style="background:#7c3aed"></span><span class="lbl">${t('archi.tool.magicConnector')}</span></button>
      </div>`}

      ${rels.length ? this.palGroup('rel', relGroup, rels.map((rel) => {
        const on = this.tool.kind === 'connect' && this.tool.rel === rel;
        const label = relLabel(rel);
        return html`<button type="button" aria-pressed=${on} class="pitem ${on ? 'on' : ''}" title=${label} @click=${(e: MouseEvent) => this.pickTool({ kind: 'connect', rel }, e)}>${this.relPreview(rel)}<span class="lbl">${label}</span></button>`;
      })) : nothing}

      ${build.length ? html`<div class="pband" data-section="build" tabindex="-1" title=${t('archi.palette.buildHint')}>${t('archi.palette.build')}</div>` : nothing}
      ${build.map(({ g, label, items }, i) =>
        this.palGroup('el:' + g, label, items.map((el) => this.elItem(el, !!q)), i === 0 && !q ? t('archi.palette.stickyHint') : ''))}

      ${common.length || documents.length || !q ? html`<div class="pband" data-section="document" tabindex="-1" title=${t('archi.palette.documentHint')}>${t('archi.palette.document')}</div>` : nothing}
      ${common.length ? html`<div class="pgrid ${q ? 'lined' : ''}">${common.map((el) => this.elItem(el, !!q))}</div>` : nothing}
      ${q ? nothing : html`<button type="button" class="pgroup pfold" aria-expanded=${this.allArchimate} @click=${() => (this.allArchimate = !this.allArchimate)}>
        <span class="ptw">${this.allArchimate ? '▼' : '▶'}</span>${t('archi.palette.allArchimate')}
      </button>`}
      ${q || this.allArchimate ? documents.map(({ g, label, items }) => this.palGroup('el:' + g, label, items.map((el) => this.elItem(el, !!q)))) : nothing}
    `;
  }

  // ---- properties ----------------------------------------------------------
  /** SPIKE: properties bound to the real model (aggregates view). */
  /**
   * The Type field: read-only, or — for the closed list of convertible types — a picker of what
   * it can become. The model refuses (and says why) when something still points at the element.
   */
  private typeField(id: string, fallback: string) {
    const entry = this.catalogById().get(id);
    const from = entry ? retypeKey(entry) : undefined;
    const targets = from ? retypeTargets(from) : [];
    if (!from || !targets.length) return html`<label>${t('archi.props.type')}</label><div class="ro">${fallback}</div>`;
    const change = (e: Event) => {
      const select = e.target as HTMLSelectElement, to = select.value;
      // Show the CURRENT type until the model says otherwise: a refused change (banner) leaves it as
      // it was, an accepted one re-renders the picker with the new type.
      select.value = from;
      if (to !== from) this.emit('modux-command', { command: { kind: 'change-element-type', id, from, to } });
    };
    return html`<label>${t('archi.props.type')}</label>
      <select .value=${from} @change=${change} title=${t('archi.props.changeTypeHint')}>
        ${/* fixed family order: options must not be reordered in place, or the select's value
            (set before its children update) would end up on the wrong one after a change */ ''}
        ${Object.keys(RETYPES).filter((k) => k === from || targets.includes(k))
          .map((k) => html`<option value=${k} ?selected=${k === from}>${RETYPES[k].label}</option>`)}
      </select>`;
  }

  /** Bound mode: the description of the selected element, edited in the model. */
  private describeField(id: string) {
    const entry = this.catalogById().get(id);
    const type = entry?.renameType;
    if (!type) return nothing;
    const set = (e: Event) => this.emit('modux-command', { command: {
      kind: 'set-element-description', type, id, description: (e.target as HTMLTextAreaElement).value } });
    return html`<label>${t('archi.props.description')}</label>
      <textarea placeholder=${t('archi.props.descriptionPlaceholder')} .value=${this.model?.descriptions?.[id] ?? ''} @change=${set}></textarea>
      ${this.stateField(id)}`;
  }
  /** There today, planned or on its way out; what is inside something follows it. */
  private stateField(id: string) {
    const at = this.stored(id);
    if (!at || at.path.length || !hasState(at.type)) return nothing;
    const element = this.store!.get(at.type, id) as Record<string, unknown> | undefined, own = ownState(element), all = this.states();
    const inherited = own ? undefined : (['FUTURE', 'DEPRECATED'] as const).find((s) => all[s].has(id)), now = own ?? inherited ?? '';
    const write = (field: string, value: string) => this.cmd({ kind: 'set-element-field', type: at.type, id, path: [field], value: value || undefined });
    const set = (e: Event) => {
      const value = (e.target as HTMLSelectElement).value;
      // a day to be withdrawn says it is on its way out
      if (value !== 'DEPRECATED' && element?.sunsetDate) write('sunsetDate', '');
      write('state', value);
    };
    return html`<label>${t('archi.state.label')}</label>
      <select data-state ?disabled=${!!inherited} title=${t(inherited ? 'archi.state.inherited' : 'archi.state.hint')} @change=${set}>
        ${(['', 'FUTURE', 'DEPRECATED'] as const).map((s) => html`<option value=${s} ?selected=${s === now}>${t(`archi.state.${s || 'today'}`)}</option>`)}</select>
      ${inherited ? html`<label></label><div class="ro">${t('archi.state.inherited')}</div>` : nothing}
      ${now === 'DEPRECATED' && hasSunset(at.type) ? html`<label>${t('archi.state.sunset')}</label>
        <input type="date" data-sunset title=${t('archi.state.sunsetHint')} .value=${String(element?.sunsetDate ?? '')}
          @change=${(e: Event) => write('sunsetDate', (e.target as HTMLInputElement).value)}>` : nothing}`;
  }
  private cmd(command: unknown) { this.emit('modux-command', { command }); }
  private propsHost(): PropsHost { return { model: this.model!, run: (c) => this.cmdHere(c, this.selectedId ? [this.selectedId] : []), select: (id) => this.select(id), kindLabel: catalogKindLabel,
    views: this.views, openView: (path) => this.emit('view-chosen', { path }) }; }
  /** A command that may bring a page to life: it joins the view, under what it was made from. */
  private cmdHere(c: ModuxCommand, near: string[]) {
    this.cmd(c);
    const by = this.view.members.filter((x) => near.includes(x.id));
    if (c.kind !== 'create-ui-page' || !by.length || this.view.members.some((x) => x.id === c.id)) return;
    const x = by.reduce((sum, b) => sum + b.x + (b.w ?? ARCHI_W) / 2, 0) / by.length - ARCHI_W / 2;
    const y = Math.max(...by.map((b) => b.y + (b.h ?? ARCHI_H))) + ARCHI_H;
    this.view = { members: [...this.view.members, { id: c.id, x: Math.round(x), y, w: ARCHI_W, h: ARCHI_H }] };
    this.emit('view-changed', { view: this.view });
  }
  private renderFields(modelId: string, owner?: AggregateRef) { return fieldsPanel(this.propsHost(), modelId, owner); }
  /** Named rules of an aggregate; their code goes in its Invariants hook (custom module). */
  private renderInvariants(aggregateId: string, invariants: { id: string; name: string }[]) {
    const nameIt = () => {
      const input = this.renderRoot.querySelector('#new-invariant') as HTMLInputElement | null;
      const name = input?.value.trim(); if (!input || !name) return;
      this.cmd({ kind: 'add-invariant', ownerId: aggregateId, id: `inv-${Date.now()}`, name });
      input.value = '';
    };
    return html`<div class="sec"><span>${t('archi.props.invariants')}</span></div>
      ${invariants.map((i) => html`<div class="rowx" style="grid-template-columns:1fr auto"><div class="ro">${i.name}</div>
        <button title=${t('archi.props.removeInvariant')} @click=${() => this.cmd({ kind: 'remove-invariant', id: i.id })}>✕</button>
        <div class="form" data-invariant=${i.name} style="grid-column:1/-1">${invariantPanel(this.propsHost(), i.id)}</div></div>`)}
      <div class="rowx" style="grid-template-columns:1fr auto"><input id="new-invariant" placeholder=${t('archi.props.newInvariantPlaceholder')} @keydown=${(e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') nameIt(); }} />
        <button @click=${nameIt}>+</button></div>`;
  }
  /** What an aggregate can do: named operations whose body is a hook in the custom module. */
  private renderOperations(aggregateId: string, operations: { id: string; name: string; intent?: string }[]) {
    const add = () => {
      const input = this.renderRoot.querySelector('#new-operation') as HTMLInputElement | null;
      const name = input?.value.trim(); if (!input || !name) return;
      this.cmd({ kind: 'add-operation', aggregateId, id: `op-${Date.now()}`, name });
      input.value = '';
    };
    return html`<div class="sec"><span>${t('archi.props.operations')}</span></div>
      ${operations.map((o) => html`<div class="rowx" style="grid-template-columns:1fr auto">
        <input .value=${o.name} @change=${(e: Event) => this.cmd({ kind: 'rename-element', type: 'operation', id: o.id, name: (e.target as HTMLInputElement).value })} />
        <button title=${t('archi.props.removeOperation')} @click=${() => this.cmd({ kind: 'remove-operation', id: o.id })}>✕</button>
        <textarea placeholder=${t('archi.props.operationIntentPlaceholder')} .value=${o.intent ?? ''}
          @change=${(e: Event) => this.cmd({ kind: 'set-operation-intent', id: o.id, intent: (e.target as HTMLTextAreaElement).value })}></textarea></div>`)}
      <div class="rowx" style="grid-template-columns:1fr auto"><input id="new-operation" placeholder=${t('archi.props.newOperationPlaceholder')} @keydown=${(e: KeyboardEvent) => { e.stopPropagation(); if (e.key === 'Enter') add(); }} />
        <button @click=${add}>+</button></div>`;
  }
  /** A use case's contract and pipeline: what it takes, what it returns, what it does. */
  /** One step alone needs no walk. */
  private renderUseCaseWalk(id: string) {
    const m = this.model!, uc = [...m.boundedContexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])].find((u) => u.id === id);
    return (uc?.steps?.length ?? 0) > 1 ? html`<modux-walkthrough .story=${useCaseWalk(uc!, this.catalogById())} .light=${this.walkOn}
      .openElement=${(target: string) => { this.hostShow(target); this.openTab('all'); }}></modux-walkthrough>` : nothing;
  }

  private renderUseCaseContract(id: string) {
    const m = this.model!;
    const uc = [...m.boundedContexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])].find((u) => u.id === id);
    if (!uc) return nothing;
    const models = m.models ?? [];
    const pick = (key: 'inputModelId' | 'outputModelId', current: string | undefined, suffix: string, label: string) => html`
      <label>${label}</label>
      <span class="colorrow"><select style="flex:1" data-part=${suffix} aria-label=${label} @change=${(e: Event) => this.cmd({ kind: 'set-use-case-contract', id, [key]: (e.target as HTMLSelectElement).value || null })}>
        <option value="" ?selected=${!current}>${t('archi.props.none')}</option>
        ${models.map((x) => html`<option value=${x.id} ?selected=${x.id === current}>${x.name}</option>`)}
      </select>
      ${current
        ? html`<button class="addprop" style="margin:0" title=${t('archi.useCase.editFields')} @click=${() => this.select(current)}>${t('archi.props.fields')}</button>`
        : html`<button class="addprop" style="margin:0" title=${t('archi.useCase.createModelHint')} @click=${() => {
            const modelId = `model-${id}-${suffix}`;
            this.cmd({ kind: 'add-model', id: modelId, name: `${uc.name}${suffix === 'in' ? 'Input' : 'Result'}` });
            this.cmd({ kind: 'set-use-case-contract', id, [key]: modelId });
            this.select(modelId);
          }}>${t('archi.useCase.create')}</button>`}</span>`;
    const contract = this.store?.get('useCases', id);
    const aiOperation = contract?.aiOperationType;
    const approver = typeof contract?.approvalRoleId === 'string' ? contract.approvalRoleId : '';
    const reviewers = (this.store?.all('roles') ?? []).filter(role => !role.anonymous &&
      (!role.projectId || !contract?.projectId || role.projectId === contract.projectId));
    const steps = uc.steps ?? [];
    // the default step name is model content: it is persisted, so it is not translated
    return html`${pick('inputModelId', uc.inputModelId, 'in', t('archi.useCase.input'))}${pick('outputModelId', uc.outputModelId, 'out', t('archi.useCase.result'))}
      <label>${t('archi.useCase.screen')}</label>
      <label class="check"><input type="checkbox" data-expose="ui" .checked=${uc.exposedAsUi === true} @change=${(e: Event) => this.cmd({ kind: 'set-use-case-contract', id, exposedAsUi: (e.target as HTMLInputElement).checked })} /> ${t('archi.useCase.screenHint')}</label>
      <label>REST</label>
      <label class="check"><input type="checkbox" .checked=${uc.exposedAsRest === true} @change=${(e: Event) => this.cmd({ kind: 'set-use-case-contract', id, exposedAsRest: (e.target as HTMLInputElement).checked })} /> ${t('archi.useCase.exposed', { path: uc.name.toLowerCase() })}</label>
      ${this.store ? html`<label for="ai-operation">${t('archi.agentReview.operation')}</label>
        <select id="ai-operation" ?disabled=${!!approver} @change=${(e: Event) => this.cmd({ kind: 'set-use-case-contract', id,
          aiOperationType: (e.target as HTMLSelectElement).value || null })}>
          <option value="" ?selected=${aiOperation !== 'QUERY' && aiOperation !== 'COMMAND'}>${t('archi.agentReview.unknown')}</option>
          <option value="QUERY" ?selected=${aiOperation === 'QUERY'}>QUERY</option>
          <option value="COMMAND" ?selected=${aiOperation === 'COMMAND'}>COMMAND</option>
        </select>` : nothing}
      ${this.store && (aiOperation === 'COMMAND' || approver) ? html`
        <label for="ai-approver">${t('archi.agentReview.approver')}</label>
        <select id="ai-approver" @change=${(e: Event) => this.cmd({ kind: 'set-use-case-contract', id,
          approvalRoleId: (e.target as HTMLSelectElement).value || null })}>
          <option value="" ?selected=${!approver}>${t('archi.agentReview.noApprover')}</option>
          ${approver && !reviewers.some(r => r.id === approver) ? html`<option selected disabled value=${approver}>${t('archi.agentReview.unknown')} · ${approver}</option>` : nothing}
          ${reviewers.map(role => html`<option value=${role.id} ?selected=${approver === role.id}>${String(role.name || role.id)}</option>`)}
        </select>
        ${approver ? html`<div class="hintx" style="grid-column:1/-1">${t('archi.agentReview.separation')}</div>` : nothing}
      ` : nothing}
      ${this.store ? accessEditor(this.store, id, command => this.cmd(command)) : nothing}
      <div class="sec"><span>${t('archi.useCase.steps')}</span><button @click=${() => this.cmd({ kind: 'add-use-case-step', useCaseId: id, id: `step-${Date.now()}`, name: t('archi.default.stepN', { n: steps.length + 1 }) })}>${t('archi.useCase.addCustomStep')}</button></div>
      ${steps.map((st, i) => html`<div class="rowx step">
        <div class="ro">${st.name ?? st.id}<span class="kind">${st.type ?? ''}</span></div>
        <button title=${t('archi.useCase.moveStepUp')} ?disabled=${i === 0} @click=${() => this.cmd({ kind: 'move-use-case-step', useCaseId: id, stepId: st.id, delta: -1 })}>↑</button>
        <button title=${t('archi.useCase.moveStepDown')} ?disabled=${i === steps.length - 1} @click=${() => this.cmd({ kind: 'move-use-case-step', useCaseId: id, stepId: st.id, delta: 1 })}>↓</button>
        <button title=${t('archi.useCase.removeStep')} @click=${() => this.cmd({ kind: 'remove-use-case-step', useCaseId: id, id: st.id })}>✕</button>
        ${st.type === 'Custom' ? html`<textarea placeholder=${t('archi.useCase.stepIntentPlaceholder')} .value=${st.intent ?? ''}
          @change=${(e: Event) => this.cmd({ kind: 'set-use-case-step-intent', useCaseId: id, stepId: st.id, intent: (e.target as HTMLTextAreaElement).value })}></textarea>` : nothing}
        ${st.aggregateId ? html`<input data-step-as=${st.id} style="grid-column:1/-1" title=${t('archi.step.as')} placeholder=${`${t('archi.step.as')}: ${t('archi.step.asPlaceholder')}`} .value=${st.as ?? ''} @keydown=${(e: KeyboardEvent) => e.stopPropagation()}
          @change=${(e: Event) => this.cmd({ kind: 'set-element-field', type: 'useCases', id, path: ['steps', st.id, 'as'], value: (e.target as HTMLInputElement).value.trim() || undefined })} />` : nothing}
      </div>`)}
      ${steps.length ? nothing : html`<div class="hintx">${t('archi.useCase.noSteps')}</div>`}
      ${resultMapping(this.propsHost(), uc)}
      <span data-part="scenarios" tabindex="-1" style="grid-column:1/-1"></span>${scenariosPanel(this.propsHost(), uc)}`;
  }
  private useCase(id: string | null) {
    const m = this.model!;
    return [...m.boundedContexts.flatMap((c) => c.useCases ?? []), ...(m.looseUseCases ?? [])].find((u) => u.id === id);
  }
  /** What a use case is, in one look: each part takes to where it is written. */
  private renderGlance() {
    const m = this.model!, uc = this.useCase(this.selectedId);
    if (!uc || this.tab !== 'main') return nothing;
    const fields = (id?: string) => m.models?.find((x) => x.id === id)?.fields ?? [];
    const list = (id?: string) => { const all = fields(id).map((f) => f.name); return id ? all.slice(0, 3).join(', ') + (all.length > 3 ? '…' : '') || t('archi.glance.noFields') : t('archi.glance.none'); };
    const rules = fields(uc.inputModelId).reduce((n, f) => n + (f.required ? 1 : 0) + (f.validations?.length ?? 0), 0);
    const scenarios = uc.scenarios?.length ?? 0, who = (m.actorUses ?? []).filter((u) => u.targetId === uc.id).map((u) => this.catalogById().get(u.actorId)?.label ?? u.actorId);
    const go = (selector: string) => () => { const at = this.renderRoot.querySelector(`.props ${selector}`) as HTMLElement | null; at?.scrollIntoView({ block: 'center' }); at?.focus(); };
    const part = (label: string, says: string, on: boolean, act: () => void, hint = '') => html`<button class=${on ? 'has' : ''} title=${hint || `${label}: ${says}`} @click=${act}><small>${label}</small>${says}</button>`;
    return html`<div class="glance" role="group" aria-label=${uc.name}>
      ${part(t('archi.useCase.input'), list(uc.inputModelId), !!uc.inputModelId, go('[data-part=in]'))}
      ${part(t('archi.useCase.result'), list(uc.outputModelId), !!uc.outputModelId, go('[data-part=out]'))}
      ${part(t('archi.useCase.screen'), t(uc.exposedAsUi ? 'archi.glance.yes' : 'archi.glance.no'), uc.exposedAsUi === true, go('[data-expose=ui]'))}
      ${part(t('archi.glance.rules'), rules ? String(rules) : t('archi.glance.none'), rules > 0, () => { if (uc.inputModelId) this.select(uc.inputModelId); else go('[data-part=in]')(); }, t('archi.glance.rulesHint'))}
      ${part(t('archi.glance.access'), who.join(', ') || t('archi.glance.nobody'), who.length > 0, () => this.openTab('analysis'), t('archi.glance.accessHint'))}
      ${part(t('archi.glance.tests'), scenarios ? t('archi.glance.pending', { n: scenarios }) : t('archi.glance.noTests'), scenarios > 0, go('[data-part=scenarios]'), t('archi.glance.testsHint'))}</div>`;
  }
  /** The type of an element that becomes code, where there is an IDE to open it. */
  private coded(id: string) { return this.runnable ? CODED.find((type) => this.store?.get(type, id)) : undefined; }
  private askCode(id: string) { this.emit('code-requested', { type: this.coded(id), id }); }
  /** What holds the selected element, from the outside in; and when it only looks as if something did. */
  private renderWhereabouts() {
    const id = this.selectedId, entry = id ? this.catalogById().get(id) : undefined;
    if (!id || !entry || this.tab !== 'main') return nothing;
    const path = pathOf(this.model!, id).slice(0, -1), drawn = this.view.members.some((m) => m.id === id) ? onlyDrawnIn(this.where(), { ...this.dropped(entry.kind, id), id }) : undefined;
    if (!path.length && !drawn && !this.canEnter(id) && !this.coded(id)) return nothing;
    return html`<div class="whereabouts">
      ${path.map((x) => html`<button title=${t('archi.level.select', { name: this.catalogById().get(x)?.label ?? x })} @click=${() => this.select(x)}>${this.catalogById().get(x)?.label ?? x}</button><span aria-hidden="true">›</span>`)}<b>${entry.label}</b>
      ${drawn ? html`<span class="stray">${t('archi.level.onlyDrawn', { name: drawn.label })}</span><button class="addprop" @click=${() => this.settle(id)}>${t('archi.level.makeReal')}</button>` : nothing}
      ${this.coded(id) ? html`<button class="addprop code" title=${t('archi.code.hint')} @click=${() => this.askCode(id)}>${t('archi.code.open')}</button>` : nothing}</div>`;
  }
  /** Bound mode, Appearance: the fill this view gives the element (presentation only). */
  private renderBoundAppearance(id: string | null) {
    const mem = id ? this.view.members.find((m) => m.id === id) : undefined;
    const entry = id ? this.catalogById().get(id) : undefined;
    if (!mem || !entry) return html`<div class="empty">${t('archi.props.selectViewElement')}</div>`;
    const layerKey = kindLayer(entry.kind);
    const layer = LAYER[layerKey];
    const fill = mem.fill ?? layer.fill;
    return html`<div class="form">
      <label>${t('archi.props.fill')}</label>
      <span class="colorrow"><input type="color" .value=${fill} @input=${(e: Event) => this.setFill((e.target as HTMLInputElement).value)} /><span class="ro">${fill}</span></span>
      ${mem.fill ? html`<label></label><button class="addprop" @click=${() => this.resetFill(mem.id)}>${t('archi.props.resetFill')}</button>` : nothing}
      <label>${t('archi.props.border')}</label><div class="ro">${t('archi.props.archimateStroke')}</div>
      <label>${t('archi.props.layer')}</label><div class="ro">${layerName(layerKey)}</div>
      <label></label><div class="ro">${t('archi.props.fillIsViewOnly')}</div></div>`;
  }
  private resetFill(id: string) {
    this.view = { members: this.view.members.map((m) => { if (m.id !== id) return m; const { fill: _f, ...rest } = m; return rest; }) };
    this.emit('view-changed', { view: this.view });
  }
  private stored(id: string): Located | undefined { return this.store ? locate(this.store, id) : undefined; }
  private renderAllFields() {
    const id = this.selectedId!;
    // an element created on its own that only exists inside another (an invariant, an operation)
    if (!this.stored(id)) return html`<div class="empty">${t('archi.all.attachFirst')}</div>`;
    return html`<modux-all-fields .store=${this.store} .model=${this.model} .elementId=${id}
      @element-chosen=${(e: CustomEvent) => this.select(e.detail.id)}></modux-all-fields>`;
  }
  /** Where the selected element is: the views that show it, who names it and what it names. */
  private renderAnalysis() {
    const id = this.selectedId;
    if (!id) return html`<div class="empty">${t('archi.props.selectModelElement')}</div>`;
    const { usedBy, uses } = whereUsed(this.store!, id);
    // the open one, as it is now: what was just drawn may not be on disk yet
    const shown = this.views?.filter((v) => (v.viewId === this.viewId ? this.view.members.some((x) => x.id === id) : v.memberIds.includes(id)));
    const hlas = (this.model?.hlas ?? []).filter((h) => h.views.some((x) => shown?.some((v) => v.file === x.view)));
    const list = (title: MessageKey, items: unknown[]) => html`<h4>${t(title)} <span class="ro">${items.length}</span></h4>
      ${items.length ? items : html`<div class="ro">${t('archi.analysis.none')}</div>`}`;
    const use = (u: Use) => html`<button class="use" title=${u.id} @click=${() => this.select(u.id)}>
      <b>${u.name}</b>${u.piece ? ` › ${u.piece}` : ''} <span class="ro">${typeLabel(rootDef(u.type) ?? u.type)} · ${fieldLabel(u.field)}</span></button>`;
    return html`<div class="analysis">
      ${shown ? list('archi.analysis.views', shown.map((v) => html`<button class="use" title=${v.path} @click=${() => this.emit('view-chosen', { path: v.path })}><b>${v.name}</b></button>`)) : nothing}
      ${hlas.length ? list('archi.analysis.hlas', hlas.map((h) => html`<button class="use" @click=${() => this.select(h.id)}><b>${h.name}</b></button>`)) : nothing}
      ${list('archi.analysis.usedBy', usedBy.map(use))}
      ${list('archi.analysis.uses', uses.map(use))}
      <modux-impact .model=${this.model} .selected=${id} .kindLabel=${catalogKindLabel}
        .choose=${(target: string, scenarios?: boolean) => { if (scenarios) this.tab = 'main'; this.select(target); }}></modux-impact></div>`;
  }
  private openTab(tab: typeof this.tab) {
    this.tab = tab;
    if (tab === 'analysis') this.readViews();
  }
  private readViews() { void this.loadViews?.().then((views) => { this.views = views; }, () => { this.views = null; }); }
  private renderBoundProps() {
    if (this.tab === 'appearance') return this.renderBoundAppearance(this.selectedId);
    if (this.tab === 'all' && this.store) return this.renderAllFields();
    if (this.tab === 'analysis' && this.store) return this.renderAnalysis();
    const m = this.model!, id = this.selectedId;
    const rename = (e: Event) => this.rename((e.target as HTMLInputElement).value);
    const bc = m.boundedContexts.find((x) => x.id === id);
    if (bc) {
      const aggs = (m.aggregates ?? []).filter((a) => a.boundedContextId === bc.id).length;
      return html`<div class="form">
        <label>${t('archi.props.name')}</label><input .value=${bc.name} @input=${rename} />
        <label>${t('archi.props.type')}</label><div class="ro">${t('archi.props.boundedContext')}</div>
        <label>${t('archi.props.subdomain')}</label><div class="ro">${bc.subdomainType}</div>
        <label>${t('archi.props.aggregates')}</label><div class="ro">${aggs}</div>
        ${this.describeField(bc.id)}</div>`;
    }
    const agg = (m.aggregates ?? []).find((a) => a.id === id);
    if (agg) {
      const ents = (m.entities ?? []).filter((x) => x.aggregateId === agg.id).length;
      const vos = (m.valueObjects ?? []).filter((x) => x.aggregateId === agg.id).length;
      return html`<div class="form">
        <label>${t('archi.props.name')}</label><input .value=${agg.name} @input=${rename} />
        ${this.typeField(agg.id, catalogKindLabel('aggregate'))}
        <label>${t('archi.props.context')}</label>
        <select .value=${agg.boundedContextId ?? ''} @change=${(e: Event) => this.emit('modux-command', { command: { kind: 'set-aggregate-context', id: agg.id, boundedContextId: (e.target as HTMLSelectElement).value } })}>
          ${m.boundedContexts.map((bc) => html`<option value=${bc.id}>${bc.name}</option>`)}
        </select>
        <label>${t('archi.props.entities')}</label><div class="ro">${ents}</div>
        <label>${t('archi.props.valueObjects')}</label><div class="ro">${vos}</div>
        ${this.describeField(agg.id)}
        ${agg.modelId ? this.renderFields(agg.modelId, agg) : nothing}
        ${this.renderInvariants(agg.id, agg.invariants ?? [])}
        ${this.renderOperations(agg.id, agg.operations ?? [])}</div>`;
    }
    const ent = (m.entities ?? []).find((x) => x.id === id);
    const vo = (m.valueObjects ?? []).find((x) => x.id === id);
    const mem = ent ?? vo;
    if (mem) {
      const cmdKind = ent ? 'set-entity-aggregate' : 'set-value-object-aggregate';
      return html`<div class="form">
        <label>${t('archi.props.name')}</label><input .value=${mem.name} @input=${rename} />
        ${this.typeField(mem.id, catalogKindLabel(ent ? 'entity' : 'value-object'))}
        <label>${t('archi.props.aggregate')}</label>
        <select .value=${mem.aggregateId ?? ''} @change=${(e: Event) => this.emit('modux-command', { command: { kind: cmdKind, id: mem.id, aggregateId: (e.target as HTMLSelectElement).value } })}>
          ${(m.aggregates ?? []).map((a) => html`<option value=${a.id}>${a.name}</option>`)}
        </select>
        ${this.describeField(mem.id)}</div>`;
    }
    // Everything else in the catalog: its name, what it is and — when it can belong to one — its context.
    const entry = id ? this.catalogById().get(id) : undefined;
    if (entry && isInfrastructure(entry.kind)) return html`<div class="form">
      <label>${catalogKindLabel(entry.kind)}</label><div class="ro">${entry.label}</div>
      <label></label><div class="hintx">${t('archi.diagram.derived')}</div></div>`;
    if (entry) {
      const flow = entry.kind === 'process' ? m.processes?.find(x => x.id === id)
        : entry.kind === 'workflow' ? m.workflows?.find(x => x.id === id) : undefined;
      const setContext = (e: Event) => this.emit('modux-command', { command: {
        kind: 'set-element-context', type: entry.contextType, id: entry.id,
        boundedContextId: (e.target as HTMLSelectElement).value || undefined } });
      const trigger = entry.kind === 'scheduler'
        ? m.boundedContexts.flatMap((c) => c.scheduledTriggers ?? []).find((t) => t.id === entry.id) : undefined;
      const setCron = (e: Event) => this.emit('modux-command', { command: {
        kind: 'set-scheduled-trigger-cron', id: entry.id, cronExpression: (e.target as HTMLInputElement).value } });
      return html`<div class="form">
        <label>${t('archi.props.name')}</label><input .value=${entry.label} @input=${rename} />
        ${this.typeField(entry.id, catalogKindLabel(entry.kind))}
        ${conceptOfKind(entry.kind) || ['note', 'area'].includes(entry.kind) || generatesNothing(entry.kind, entry.renameType) ? html`<label></label><div class="hintx" style="grid-column:2">${t('archi.props.documentsOnly')}</div>` : nothing}
        ${entry.kind === 'scheduler' ? html`<label>${t('archi.props.cron')}</label>
          <input title=${t('archi.props.cronHint')} .value=${trigger?.cronExpression ?? ''} @change=${setCron} />
          <label>${t('archi.props.triggers')}</label><div class="ro">${m.boundedContexts.flatMap((c) => c.useCases ?? []).find((u) => u.id === trigger?.useCaseId)?.name ?? t('archi.props.triggersNone')}</div>` : nothing}
        ${entry.contextType ? html`<label>${t('archi.props.context')}</label>
          <select .value=${entry.ownerId ?? ''} @change=${setContext}>
            <option value="">${t('archi.props.noContext')}</option>
            ${m.boundedContexts.map((c) => html`<option value=${c.id} ?selected=${c.id === entry.ownerId}>${c.name}</option>`)}
          </select>` : nothing}
        ${this.describeField(entry.id)}
        ${entry.kind === 'deployment' ? html`<label>${t('archi.props.port')}</label>
          <input type="number" min="1" max="65535" placeholder="8080" .value=${String(m.services?.find((x) => x.id === entry.id)?.port ?? '')}
            @change=${(e: Event) => this.cmd({ kind: 'set-service-port', id: entry.id, port: (e.target as HTMLInputElement).value })} />` : nothing}
        ${flow && this.store ? html`<modux-walkthrough .story=${walkthrough(flow, this.store)}
          .light=${this.walkOn} .openElement=${(target: string) => { this.hostShow(target); this.openTab('all'); }}></modux-walkthrough>` : nothing}
        ${entry.kind === 'workflow' && flow && this.store ? html`
          <modux-workflow-trace .flow=${flow} .store=${this.store}></modux-workflow-trace>` : nothing}
        ${specificProps(this.propsHost(), entry.kind, entry.id)}
        ${entry.kind === 'person' ? html`<label>${t('archi.actor.login')}</label>
          <label class="check"><input type="checkbox" data-anonymous .checked=${this.model?.actors?.find((a) => a.id === entry.id)?.anonymous === true} @change=${(e: Event) => this.cmd({ kind: 'set-element-field', type: 'roles', id: entry.id, path: ['anonymous'], value: (e.target as HTMLInputElement).checked ? true : undefined })} /> ${t('archi.actor.anonymous')}</label>` : nothing}
        ${entry.kind === 'usecase' || entry.kind === 'policy' ? html`${this.renderUseCaseContract(entry.id)}${this.renderUseCaseWalk(entry.id)}` : nothing}
      </div>`;
    }
    if (id?.startsWith('mapping:')) return html`<div class="form">${mappingPanel(this.propsHost(), id.slice(8))}</div>`;
    const analysis = m.functionalAnalyses?.find((a) => a.id === id);
    if (analysis) return html`<div class="form"><label>${t('archi.props.name')}</label><input .value=${analysis.name}
      @change=${(e: Event) => this.cmd({ kind: 'set-element-field', type: 'functionalAnalyses', id: analysis.id, path: ['name'], value: (e.target as HTMLInputElement).value })} />
      ${analysisPanel(this.propsHost(), analysis)}</div>`;
    const hla = m.hlas?.find((h) => h.id === id);
    if (hla) return html`<div class="form"><label>${t('archi.props.name')}</label><input .value=${hla.name}
      @change=${(e: Event) => this.cmd({ kind: 'set-element-field', type: 'hlas', id: hla.id, path: ['name'], value: (e.target as HTMLInputElement).value })} />
      ${hlaPanel(this.propsHost(), hla)}</div>`;
    // no panel of its own: everything it has
    if (id && this.stored(id)) return this.renderAllFields();
    return html`<div class="empty">${t('archi.props.selectModelElement')}</div>`;
  }

  private renderProps() {
    if (this.bound) return this.renderBoundProps();
    const n = this.selectedNode();
    if (!n) {
      const edge = this.selectedEdge();
      if (edge) return this.renderEdgeProps(edge);
      return html`<div class="empty">${t('archi.props.selectTreeOrCanvasElement')}</div>`;
    }
    const layer = layerName(kindLayer(n.kind));
    const m = this.metaOf(n.id);
    if (this.tab === 'appearance')
      return html`<div class="form">
        <label>${t('archi.props.fill')}</label>
        <span class="colorrow"><input type="color" .value=${n.fill ?? '#ffffff'} @input=${(e: Event) => this.setFill((e.target as HTMLInputElement).value)} /><span class="ro">${n.fill}</span></span>
        <label>${t('archi.props.border')}</label><div class="ro">${t('archi.props.archimateStroke')}</div>
        <label>${t('archi.props.layer')}</label><div class="ro">${layer}</div></div>`;
    if (this.tab === 'properties') return this.renderPropsTable();
    return html`<div class="form">
      <label>${t('archi.props.name')}</label><input .value=${n.label} @input=${(e: Event) => this.rename((e.target as HTMLInputElement).value)} />
      <label>${t('archi.props.type')}</label><div class="ro">${n.kind}</div>
      <label>${t('archi.props.layer')}</label><div class="ro">${layer}</div>
      <label>${t('archi.props.documentation')}</label><textarea placeholder=${t('archi.props.elementDocPlaceholder')} .value=${m.doc} @input=${(e: Event) => this.setDoc((e.target as HTMLTextAreaElement).value)}></textarea></div>`;
  }

  // ---- menus ---------------------------------------------------------------
  private renderConnectMenu() {
    if (!this.connectMenu) return nothing;
    const m = this.connectMenu;
    return html`<div class="menu" style="left:${m.x}px;top:${m.y}px">
      <div class="mhead">${m.src.label} → ${m.tgt.label}</div>
      ${m.options.map((o) => html`<button class="mi two" title=${o.hint} @click=${() => { this.connectMenu = null; this.applyConnect(o, m.src, m.tgt); this.afterConnect(); this.canvasEl?.focus(); }}><span>${o.label}</span>
        ${o.effect ? html`<small class=${o.effect}>${t(`archi.effect.${o.effect}`)}</small>` : nothing}</button>`)}
    </div>`;
  }
  private applyConnect(o: ConnectOption, src: SceneNode, tgt: SceneNode) {
    this.gestureNotice = null;
    o.apply();
    // a gesture that could not go ahead says why (e.g. a flow needs to know who emits the event)
    const done = t('archi.toast.connected', { action: o.label, source: src.label, target: tgt.label });
    // who may do what is not to be changed in passing
    if (this.gestureNotice === null && o.effect === 'access') this.flash(`${done} · ${t('archi.effect.access')}`, false, 6000);
    else this.flash(this.gestureNotice ?? done, this.gestureNotice !== null);
  }
  private gestureNotice: string | null = null;
  /** Whether the toast says that something was not done. */
  private refused = false;

  /** A hand-drawn ArchiMate relation between two elements of the model (`archimateRelations`). */
  private addArchimateRelation(rel: string, a: SceneNode, b: SceneNode) {
    const id = `ar-${a.id}-${b.id}-${rel}`;
    if ((this.model?.archimateRelations ?? []).some((r) => r.id === id)) return;
    this.emit('modux-command', { command: { kind: 'add-archimate-relation', id, sourceId: a.id, targetId: b.id, type: rel } });
    this.flash(t('archi.toast.connected', { action: relLabel(rel), source: a.label, target: b.label }));
  }
  /** Every ArchiMate relation drawable between two nodes, as connect-menu options. */
  private archimateConnectOptions(src: SceneNode, tgt: SceneNode): ConnectOption[] {
    return REL_TYPES.flatMap((rel) => {
      const dir = archiDirection(rel, src.kind, tgt.kind);
      if (!dir) return [];
      const [a, b] = dir === 'forward' ? [src, tgt] : [tgt, src];
      const label = `${relLabel(rel)} — ${a.label} → ${b.label}`;
      return [{ id: `archimate:${rel}`, label, hint: label, apply: () => this.addArchimateRelation(rel, a, b), effect: 'drawing' as const }];
    });
  }
  /**
   * The slice of the classic editor's host the connection vocabulary needs: the model and a way
   * to issue commands. The pickers and view plumbing it can also ask for have no counterpart in
   * this canvas, so they are inert.
   */
  private gestureHost(run = (c: unknown) => this.cmd(c)): GestureHost {
    const self = this;
    const none = () => undefined;
    return {
      get model() { return self.model!; },
      command: run,
      emit: (name: string, detail?: { message?: string }) => { if (name === 'modux-notice' && detail?.message) self.gestureNotice = detail.message; },
      sceneFor: () => self.scene, owningProcessOf: none, owningUseCaseOf: none,
      owningWorkflowOf: none, owningApiOf: none, menuEntryIn: () => null, newMenuItemId: (l: string) => l,
      openExtDepPicker: none, openRelationPicker: none, openConnectPicker: none,
      nodeClientRect: () => null, clearSelection: none, expandNode: none,
    } as unknown as GestureHost;
  }
  private renderMenu() {
    if (!this.menu) return nothing;
    const m = this.menu;
    return html`<div class="menu" style="left:${m.x}px;top:${m.y}px">
      <div class="mhead">${m.src.label} → ${m.tgt.label}</div>
      ${m.opts.map((o) => html`<div class="mi" @click=${() => this.pickFromMenu(o)}>${this.relPreview(o.type)}<span>${relLabel(o.type)}</span>${o.reverse ? html`<span class="rev">${t('archi.menu.reverse')}</span>` : nothing}</div>`)}
    </div>`;
  }
  private renderCreateMenu() {
    if (!this.createMenu) return nothing;
    const m = this.createMenu;
    return html`<div class="menu" style="left:${m.x}px;top:${m.y}px">
      <div class="mhead">${t('archi.menu.createFrom', { name: m.src.label })}</div>
      ${[...this.paletteTools().filter((e) => e.kind !== 'junction'), ...ELEMENT_TOOLS.filter((e) => COMMON_CONCEPTS.has(conceptOfKind(e.kind) ?? ''))].map((el) => {
        const opts = validRelations(m.src.kind, el.kind);
        const expanded = this.createExpand === el.kind;
        return html`
          <div class="mi" @click=${() => this.toggleCreateExpand(el.kind)}>
            ${this.elIcon(el.kind)}<span>${toolLabel(el)}</span><span class="rev">${opts.length ? (expanded ? '▾' : '▸') : ''}</span>
          </div>
          ${expanded ? html`
            <div class="mi sub" @click=${() => this.pickCascade(el, null)}><span class="subl">${t('archi.menu.createOnly')}</span></div>
            ${opts.map((o) => html`<div class="mi sub" @click=${() => this.pickCascade(el, o)}>
              <span class="subl">${this.relPreview(o.type)}</span><span>${relLabel(o.type)}</span>${o.reverse ? html`<span class="rev">${t('archi.menu.reverse')}</span>` : nothing}</div>`)}
          ` : nothing}
        `;
      })}
    </div>`;
  }

  /** Where this view is, how to go back, and how to go further in. */
  private renderRoute() {
    if (!this.bound || !this.loadViews) return nothing;
    const m = this.model!, subject = subjectOf(m, this.viewId), path = subject ? pathOf(m, subject) : [], name = (id: string) => this.catalogById().get(id)?.label ?? id;
    const above = path.at(-2), chosen = this.selectedId && this.canEnter(this.selectedId) ? this.selectedId : undefined;
    const project = this.store?.all('projects')[0]?.name, outer = outerViews(m, this.views ?? []).some((v) => v.viewId !== this.viewId);
    return html`<nav class="route" aria-label=${t('archi.level.route')}>
      ${subject ? html`<button class="back" title=${above ? t('archi.level.backTo', { name: name(above) }) : t('archi.level.backOut')} @click=${(e: MouseEvent) => (above ? void this.enter(above) : void this.openOuter(e))}>‹ ${t('archi.level.back')}</button>` : nothing}
      <button data-outer ?disabled=${!outer} title=${t('archi.level.outer')} @click=${(e: MouseEvent) => void this.openOuter(e)}>${project ? String(project) : t('archi.level.project')}</button>
      ${path.slice(0, -1).map((x) => html`<span aria-hidden="true">›</span><button @click=${() => void this.enter(x)}>${name(x)}</button>`)}
      <span aria-hidden="true">›</span><b aria-current="page">${subject ? name(subject) : this.viewName || t('archi.level.thisView')}</b>${subject ? html`<small>${catalogKindLabel(this.catalogById().get(subject)!.kind)}</small>` : nothing}
      <span class="spacer"></span>
      ${chosen ? html`<button class="in" data-enter=${chosen} @click=${() => void this.enter(chosen)}>${t('archi.level.enter', { name: name(chosen) })} ›</button>` : nothing}</nav>`;
  }
  private renderLevelMenu() {
    const l = this.levelMenu; if (!l) return nothing;
    const name = l.id && (this.catalogById().get(l.id)?.label ?? l.id);
    return html`<div class="ctxback" @pointerdown=${() => (this.levelMenu = null)}></div><div class="menu" data-levels style="left:${Math.min(l.x, innerWidth - 300)}px;top:${l.y}px">
      <div class="mhead">${name ? t('archi.level.inside', { name }) : t('archi.level.outer')}</div>
      ${l.views.map((v) => html`<button class="mi" @click=${() => { this.levelMenu = null; this.emit('view-chosen', { path: v.path }); }}>${t('archi.level.open', { name: v.name })}</button>`)}
      ${l.id ? html`<button class="mi two" @click=${() => this.createLevel(l.id!)}><span>${t('archi.level.create', { name: name! })}</span><small>${t('archi.level.createHint')}</small></button>` : nothing}</div>`;
  }
  /** An empty view says what to begin with. Everything else goes on working around it. */
  private renderStart() {
    if (!this.bound || this.scene.nodes.length) return nothing;
    const others = (this.views ?? []).filter((v) => !this.viewId || v.viewId !== this.viewId), some = this.catalogById().size > 0;
    const start = (kind: string, title: MessageKey, about: MessageKey) => html`<button data-start=${kind} @click=${() => this.startWith(kind)}>${this.elIcon(ARCHIMATE_SYMBOL[kind] ?? kind)}<b>${t(title)}</b><small>${t(about)}</small></button>`;
    return html`<div class="start"><h2>${t('archi.start.title')}</h2>
      <div class="ways">${start('system', 'archi.start.system', 'archi.start.systemAbout')}${start('person', 'archi.start.person', 'archi.start.personAbout')}${start('am:Requirement', 'archi.start.requirement', 'archi.start.requirementAbout')}</div>
      <p>${t(some ? 'archi.start.orCatalog' : 'archi.start.orPalette')}</p>
      ${others.length ? html`<p class="open">${t('archi.start.openView')} ${others.slice(0, 4).map((v) => html`<button @click=${() => this.emit('view-chosen', { path: v.path })}>${v.name}</button>`)}</p>` : nothing}</div>`;
  }

  render() {
    const matches = this.bound && this.treeQuery.trim() && !this.treeMin ? this.searchResults() : undefined;
    const tool = this.tool, floats = this.overlays ?? (this.roomy && !this.docked);
    const hint = this.painter !== null ? t('archi.hint.formatPainter')
      : tool.kind === 'place' ? t('archi.hint.place', { element: toolLabel(tool.el) })
      : tool.kind === 'connect' ? t('archi.hint.connect', {
          tool: tool.rel === null ? t('archi.tool.magicConnectorName') : t('archi.hint.relationTool', { relation: relLabel(tool.rel) }) })
      : '';
    return html`
      ${this.diagramPicker()}
      ${this.loadViews ? this.viewPicker() : nothing}
      <div class="toolbar">
        ${this.runnable && this.store ? html`<button @click=${() => this.emit('design-requested', null)}>Design review</button>
          <button @click=${() => this.emit('evolve-requested', this.selectedId)}>${language() === 'es' ? 'Evolucionar' : 'Evolve'}</button>` : nothing}
        <span class="brand">modux ${this.loadViews
          ? html`<button @click=${this.browseViews}>${t('archi.views.title')}</button>`
          : html`<small>${t('archi.toolbar.brandView')}</small>`}</span>
        ${hint ? html`<span class="hint">${t('archi.hint.escCancels', { hint })}</span>` : nothing}
        ${this.selectedIds.length >= 2 ? html`<span class="aligngrp">
          <button title=${t('archi.align.left')} @click=${() => this.align('left')}>⇤</button>
          <button title=${t('archi.align.centerH')} @click=${() => this.align('centerH')}>⇔</button>
          <button title=${t('archi.align.right')} @click=${() => this.align('right')}>⇥</button>
          <span class="asep"></span>
          <button title=${t('archi.align.top')} @click=${() => this.align('top')}>⤒</button>
          <button title=${t('archi.align.middleV')} @click=${() => this.align('middleV')}>⇳</button>
          <button title=${t('archi.align.bottom')} @click=${() => this.align('bottom')}>⤓</button>
        </span>` : nothing}
        <div class="spacer"></div>
        ${this.runnable ? html`<button class="run" title=${t('archi.toolbar.runHint')} @click=${() => this.emit('run-requested', null)}>▶ ${t('archi.toolbar.run')}</button>
          <button title=${t('archi.toolbar.checkHint')} @click=${() => this.emit('check-requested', null)}>${t('archi.toolbar.check')}</button>
          <button title=${t('archi.toolbar.matrixHint')} @click=${() => this.emit('matrix-requested', null)}>${t('archi.toolbar.matrix')}</button>
          <button title=${t('archi.toolbar.timelineHint')} @click=${() => this.emit('timeline-requested', null)}>${t('archi.toolbar.timeline')}</button>
          <button title=${t('archi.toolbar.changesHint')} @click=${() => this.emit('changes-requested', null)}>${t('archi.toolbar.changes')}</button>` : nothing}
        <button class=${tool.kind === 'select' ? 'on' : ''} aria-label=${t('archi.tool.select')} title=${t('archi.tool.select')} @click=${() => this.resetTool()}>${this.narrow ? '⬚' : t('archi.tool.select')}</button>
        <button aria-label=${t('archi.tool.formatPainter')} title=${t('archi.tool.formatPainterHint')}
          class=${this.painter !== null ? 'on' : ''} @click=${() => this.toggleFormatPainter()}>${this.painter !== null
            ? html`<span class="swatch" style="background:${this.painter};display:inline-block;width:12px;height:12px;border:1px solid #5C5C5C;margin-right:6px;vertical-align:-1px"></span>`
            : nothing}${this.narrow ? '🖌' : t('archi.tool.formatPainter')}</button>
        <button class=${tool.kind === 'connect' && tool.rel === null ? 'on' : ''} @click=${() => (this.tool = { kind: 'connect', rel: null })}>${t('archi.tool.magicConnector')}</button>
      </div>

      ${this.treeMin ? html`<div class="panel tree min">
        <button class="treetoggle" aria-expanded="false" title=${t('archi.tree.expand')} aria-label=${t('archi.tree.expand')} @click=${() => this.toggleTree()}>»</button>
        <span @click=${() => this.toggleTree()}>${this.bound ? t('archi.tree.catalog') : t('archi.tree.model')}</span>
      </div>` : html`<div class="panel tree">
        <header>${this.bound ? t('archi.tree.catalog') : t('archi.tree.model')}<button class="treetoggle" aria-expanded="true" title=${t('archi.tree.minimize')} aria-label=${t('archi.tree.minimize')} @click=${() => this.toggleTree()}>«</button></header>
        <input class="treesearch" type="search" placeholder=${t(this.bound ? 'archi.tree.searchCatalog' : 'archi.tree.searchPlaceholder')}
          aria-label=${t(this.bound ? 'archi.tree.searchCatalog' : 'archi.tree.searchPlaceholder')}
          role=${this.bound ? 'combobox' : nothing} aria-expanded=${this.bound ? !!matches : nothing}
          aria-controls=${matches ? 'catalog-results' : nothing} aria-describedby=${matches ? 'catalog-hint' : nothing}
          aria-activedescendant=${matches && matches.active >= 0 ? `match-${matches.active}` : nothing}
          .value=${this.treeQuery} @keydown=${this.searchKeys}
          @input=${(e: Event) => this.updateSearch((e.target as HTMLInputElement).value)} />
        ${this.bound && !matches ? html`<button data-system-diagram @click=${this.openDiagram}>+ ${t('archi.diagram.title')}</button>` : nothing}
        ${this.bound ? html`<modux-deployments ?hidden=${!!matches} .store=${this.store} .services=${this.model?.services ?? []}></modux-deployments>` : nothing}
        ${this.store && this.model?.aiAgents?.length ? html`<modux-agent-review ?hidden=${!!matches} .store=${this.store}
          .agents=${this.model.aiAgents} .openElement=${(id: string) => this.hostReview(id)}></modux-agent-review>` : nothing}
        ${matches ? this.renderMatches(matches) : html`
        ${this.bound && this.store ? html`<select class="newany" aria-label=${t('archi.tree.newElement')} @change=${this.createAny}>
          <option value="">+ ${t('archi.tree.newElement')}</option>
          ${ROOT_TYPES.map((type) => ({ type, name: typeLabel(rootDef(type)!) })).sort((a, b) => a.name.localeCompare(b.name))
            .map(({ type, name }) => html`<option value=${type}>${name}</option>`)}</select>` : nothing}
        <div class="body">${this.renderTree()}</div>`}
      </div>`}

      ${this.runnable && this.store ? html`<modux-diagram-review></modux-diagram-review>` : nothing}
      <div class="canvas-wrap">${this.renderRoute()}<div class="stage" @contextmenu=${this.onContextMenu}>
        <modux-canvas archimate
          .cargoOf=${this.cargoOf} .quietWhenEmpty=${this.bound}
          .landing=${this.dropHint?.box ? { id: this.dropHint.box, soft: this.dropHint.soft } : null}
          @node-dragging=${this.onNodeDragging}
          @dragging-ended=${() => (this.dropHint = null)}
          @placing=${this.onPlacing}
          @element-activated=${(e: Event) => { const d = (e as CustomEvent).detail; if (this.bound && this.canEnter(d.id)) void this.enter(d.id); }}
          .scene=${this.canvasScene} .selectedId=${this.selectedId} .selectedIds=${this.selectedIds}
          .edgePoints=${this.displayedBends}
          .hideMinimap=${!floats}
          .fitInsets=${{ top: this.runnable ? 48 : 0, right: 48, bottom: 48 }}
          .tool=${this.canvasTool} .connectValidator=${this.validator}
          @edge-points-changed=${(e: CustomEvent<{ id: string; points: Point[]; auto?: boolean }>) => {
            const { id, points, auto } = e.detail;
            if (auto && !Object.hasOwn(this.edgePoints, id)) return;
            if (!auto) {
              this.commit();
              if (this.bound) this.emit('bends-changing', null);
            }
            this.edgePoints = { ...this.edgePoints, [id]: points };
          }}
          @element-selected=${this.onCanvasSelected}
          @element-multi-toggled=${this.onMultiToggle}
          @nodes-boxed=${this.onBoxed}
          @selection-cleared=${this.onSelCleared}
          @node-moved=${this.onNodeMoved}
          @nodes-moved=${this.onNodesMoved}
          @node-resized=${this.onNodeResized}
          @node-renamed=${this.onNodeRenamed}
          @node-collapse-toggled=${this.onCollapseToggled}
          @delete-requested=${this.onDeleteReq}
          @delete-selection-requested=${this.onDeleteSel}
          @undo-requested=${() => this.undo()}
          @redo-requested=${() => this.redo()}
          @place-requested=${this.onPlace}
          @connect-committed=${this.onCommitted}
          @connect-rejected=${this.onRejected}
          @connect-on-empty=${this.onConnectEmpty}></modux-canvas>
        ${this.runnable && this.store ? html`<button data-review style="position:absolute;left:12px;top:12px;z-index:6;border:1px solid #cbd5e1;background:white;color:#1d4ed8;padding:6px 10px;border-radius:6px;cursor:pointer"
          @click=${() => this.renderRoot.querySelector<DiagramReview>('modux-diagram-review')?.show(this.displayScene, this.store!)}>${t('archi.review.title')}</button>` : nothing}
        <div class="zoombar">
          <button title=${t('archi.zoom.in')} @click=${() => this.canvasEl?.zoomBy(1.2)}>+</button>
          <button title=${t('archi.zoom.out')} @click=${() => this.canvasEl?.zoomBy(0.8)}>−</button>
          <button title=${t('archi.zoom.fit')} @click=${() => this.canvasEl?.fit()}>⤢</button>
          <button data-overlays title=${t(floats ? 'canvas.minimap.hide' : 'canvas.minimap.show')} aria-label=${t(floats ? 'canvas.minimap.hide' : 'canvas.minimap.show')}
            aria-pressed=${String(floats)} @click=${async () => {
              this.overlays = !floats;
              await this.updateComplete;
              await this.canvasEl?.updateComplete;
              this.canvasEl?.fit();
            }}>▧</button>
          ${this.runnable ? html`<button data-page title=${t('archi.page.export')} aria-label=${t('archi.page.export')} ?disabled=${!this.scene.nodes.length}
            @click=${() => this.emit('page-requested', null)}>↗</button>` : nothing}
        </div>
        ${this.renderStart()}
        ${floats && this.scene.nodes.length ? html`<div class="legend">${(() => {
          const used = new Set(this.scene.nodes.map((n) => kindLayer(n.kind)));
          return (Object.keys(LAYER) as LayerKey[]).filter((k) => used.has(k)).map((k) => html`<span class="k"><span class="sw" style="background:${LAYER[k].fill};border-color:${LAYER[k].stroke}"></span>${layerName(k)}</span>`);
        })()}</div>` : nothing}
      </div></div>

      <div class="panel palette" @keydown=${this.paletteKeys}>
        <div class="presize" title=${t('archi.palette.resizeHint')} @pointerdown=${this.startPaletteResize}></div>
        <header>${t('archi.palette.title')}</header>
        <input class="treesearch" type="search" aria-label=${t('archi.palette.searchLabel')} placeholder=${t('archi.palette.searchPlaceholder')} .value=${this.paletteQuery}
          @input=${(e: Event) => {
            this.paletteQuery = (e.target as HTMLInputElement).value;
            this.renderRoot.querySelector('.palette .body')?.scrollTo(0, 0);
          }} />
        ${this.paletteQuery.trim() ? nothing : html`<nav aria-label=${t('archi.palette.title')}>
          ${([['rel', t('archi.palette.relations')], ['build', t('archi.palette.build')], ['document', t('archi.palette.document')]]).map(([section, label]) =>
            html`<button type="button" @click=${() => this.jumpToPalette(section)}>${label}</button>`)}
        </nav>`}
        <div class="body">${this.renderPalette()}</div>
      </div>

      ${this.showsProps ? html`<div class="panel props">
        <div class="tabs">${(this.bound ? (this.store ? ['main', 'all', 'analysis', 'appearance'] as const : ['main', 'appearance'] as const) : ['main', 'appearance', 'properties'] as const).map((tb) => html`
          <button class=${this.tab === tb ? 'on' : ''} @click=${() => this.openTab(tb)}>${tb === 'main' ? t('archi.tab.main') : tb === 'all' ? t('archi.tab.all') : tb === 'analysis' ? t('archi.tab.analysis') : tb === 'appearance' ? t('archi.tab.appearance') : t('archi.tab.properties')}</button>`)}</div>
        ${this.bound ? html`${this.renderWhereabouts()}${this.renderGlance()}` : nothing}
        <div class="body" @keydown=${(e: KeyboardEvent) => { const at = e.composedPath()[0]; if (e.key === 'Enter' && at instanceof HTMLInputElement && at.type !== 'checkbox') this.canvasEl?.focus(); }}>${this.renderProps()}</div>
      </div>` : nothing}

      ${this.renderMenu()}${this.renderConnectMenu()}${this.renderCreateMenu()}${this.renderLevelMenu()}
      ${this.ctx ? html`
        <div class="ctxback" @pointerdown=${() => (this.ctx = null)} @contextmenu=${(e: Event) => e.preventDefault()}></div>
        <div class="menu" style="left:${this.ctx.x}px;top:${this.ctx.y}px">
          ${this.bound && this.canEnter(this.ctx.id) ? html`<button class="mi" @click=${() => void this.enter(this.ctx!.id, this.ctx!)}>${t('archi.level.enter', { name: this.node(this.ctx.id)?.label ?? '' })} <span class="rev">↵</span></button>` : nothing}
          ${this.coded(this.ctx.id) ? html`<button class="mi" @click=${() => { const { id } = this.ctx!; this.ctx = null; this.askCode(id); }}>${t('archi.code.open')}</button>` : nothing}
          <button class="mi" @click=${() => this.ctxRename()}>${t('archi.context.rename')} <span class="rev">F2</span></button>
          ${this.node(this.ctx.id)?.parentId ? html`<div class="mi" @click=${() => this.ctxUnnest()}>${t('archi.context.unnest')}</div>` : nothing}
          ${this.renderModelContextItems(this.ctx.id)}
          <button class="mi" @click=${() => this.ctxDelete()}>${this.bound ? t('archi.context.removeFromView', { name: this.node(this.ctx.id)?.label ?? '' }) : t('archi.context.delete')} <span class="rev">${t('archi.context.deleteKey')}</span></button>
          ${this.bound ? this.renderDeletion(this.ctx.id) : nothing}
        </div>` : nothing}
      ${this.toast ? html`<div class="toast" ?data-refused=${this.refused}>${this.toast}</div>` : nothing}
      ${this.dropHint ? html`<div class="drop-hint ${this.dropHint.soft ? 'soft' : ''}" role="status" style="left:${this.dropHint.x}px;top:${this.dropHint.y + 26}px">${this.dropHint.text}</div>` : nothing}
      ${this._paletteDrag?.moved
        ? html`<div class="drag-ghost" style="left:${this._paletteDrag.x}px;top:${this._paletteDrag.y}px">${toolLabel(this._paletteDrag.el)}</div>`
        : nothing}
      ${this._catalogDrag?.moved
        ? html`<div class="drag-ghost" style="left:${this._catalogDrag.x}px;top:${this._catalogDrag.y}px">${this._catalogDrag.entry.label}</div>`
        : nothing}
    `;
  }
}
