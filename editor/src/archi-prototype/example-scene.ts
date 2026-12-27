/**
 * Prototype-only example scene: a tiny modux domain dressed in ArchiMate-style
 * notation, so we can validate the "look & feel de Archi" over the real
 * `modux-canvas`. NOT wired to the store — handcrafted geometry on purpose.
 */
import type { Scene } from '../scene.js';
import { t, type MessageKey } from '../i18n/index.js';
import { ARCHIMATE_CONCEPTS, archimateKind } from './archimate-concepts.js';

/** ArchiMate-ish pastel fills, mapped to modux concept groups (the "layers"). */
export const LAYER = {
  context:      { fill: '#F5DEAA', stroke: '#C9A85E', nameKey: 'archi.layer.context' },
  domain:       { fill: '#B5FFFF', stroke: '#5AA9A9', nameKey: 'archi.layer.domain' },
  event:        { fill: '#FFE3B5', stroke: '#D69A3E', nameKey: 'archi.layer.event' },
  behavior:     { fill: '#FFFFB5', stroke: '#C9C05E', nameKey: 'archi.layer.behavior' },
  orchestration:{ fill: '#EDE9FE', stroke: '#7C3AED', nameKey: 'archi.layer.orchestration' },
  api:          { fill: '#E0E7FF', stroke: '#4F46E5', nameKey: 'archi.layer.api' },
  external:     { fill: '#F1F5F9', stroke: '#64748B', nameKey: 'archi.layer.external' },
  ai:           { fill: '#F3E8FF', stroke: '#9333EA', nameKey: 'archi.layer.ai' },
  ui:           { fill: '#CCFBF1', stroke: '#0D9488', nameKey: 'archi.layer.ui' },
  tech:         { fill: '#DCFCE7', stroke: '#16A34A', nameKey: 'archi.layer.tech' },
  // ArchiMate elements with no modux concept, in Archi's own layer colours.
  'am-business':       { fill: '#FFFFB5', stroke: '#B2B27E', nameKey: 'archi.layer.am.business' },
  'am-application':    { fill: '#B5FFFF', stroke: '#7EB2B2', nameKey: 'archi.layer.am.application' },
  'am-technology':     { fill: '#C9E7B7', stroke: '#8CA180', nameKey: 'archi.layer.am.technology' },
  'am-physical':       { fill: '#C9E7B7', stroke: '#8CA180', nameKey: 'archi.layer.am.physical' },
  'am-motivation':     { fill: '#CCCCFF', stroke: '#8E8EB2', nameKey: 'archi.layer.am.motivation' },
  'am-strategy':       { fill: '#F5DEAA', stroke: '#AB9B76', nameKey: 'archi.layer.am.strategy' },
  'am-implementation': { fill: '#FFE0E0', stroke: '#B29C9C', nameKey: 'archi.layer.am.implementation' },
  'am-other':          { fill: '#FBB875', stroke: '#AF8051', nameKey: 'archi.layer.am.other' },
} as const satisfies Record<string, { fill: string; stroke: string; nameKey: MessageKey }>;

export type LayerKey = keyof typeof LAYER;

/** The display name of a layer, in the current language. */
export function layerName(key: LayerKey): string {
  return t(LAYER[key].nameKey);
}

/** One row of the model tree (left panel). Mirrors the scene node ids. */
export interface TreeNode {
  id: string;
  label: string;
  symbol: string;
  layer: LayerKey;
  children?: TreeNode[];
}

/** The model tree, grouped by bounded context — the Archi "Model Tree". */
export const TREE: TreeNode[] = [
  {
    id: 'ctx-ventas', label: 'Ventas', symbol: 'component', layer: 'context',
    children: [
      { id: 'agg-pedido', label: 'Pedido', symbol: 'aggregate', layer: 'domain' },
      { id: 'ent-linea', label: 'LíneaPedido', symbol: 'entity', layer: 'domain' },
      { id: 'evt-confirmado', label: 'PedidoConfirmado', symbol: 'event', layer: 'event' },
      { id: 'uc-confirmar', label: 'ConfirmarPedido', symbol: 'usecase', layer: 'behavior' },
    ],
  },
  {
    id: 'ctx-inventario', label: 'Inventario', symbol: 'component', layer: 'context',
    children: [
      { id: 'agg-producto', label: 'Producto', symbol: 'aggregate', layer: 'domain' },
    ],
  },
  { id: 'actor-cliente', label: 'Cliente', symbol: 'person', layer: 'behavior' },
];

/** modux concept kind → ArchiMate-accurate type icon (a `SYMBOLS` key in modux-canvas). */
export const ARCHIMATE_SYMBOL: Record<string, string> = {
  component: 'am-component', aggregate: 'am-aggregate', entity: 'am-object',
  'value-object': 'value-object', invariant: 'shield', 'read-model': 'readmodel', policy: 'usecase',
  event: 'am-event', usecase: 'am-function', person: 'am-actor', service: 'am-service',
  // High-level constructs (reuse existing glyphs).
  workflow: 'process', 'workflow-step': 'gear', 'workflow-split': 'fork', 'workflow-join': 'join', 'use-case-step': 'gear', 'operation-step': 'gear', 'model-field': 'field', 'gateway-operation': 'gear', 'external-table': 'am-object', 'model-mapping': 'flow', 'etl-flow': 'flow',
  api: 'interface', 'api-operation': 'gear', 'proxy-api': 'interface', 'integration-event': 'event',
  'external-system': 'component', 'identity-provider': 'key',
  'ai-agent': 'robot', 'mcp-gateway': 'plug', rag: 'lens',
  'ui-app': 'component', page: 'interface', 'menu-item': 'field',
  // Módulos (patrones arquitectónicos que se materializan como módulos).
  database: 'readmodel', topic: 'event', broker: 'am-deployment',
  deployment: 'am-deployment',
  module: 'gear', bff: 'interface', acl: 'am-acl', 'api-gateway': 'am-gateway',
  adapter: 'plug', saga: 'process', projector: 'readmodel', scheduler: 'clock',
  // Catalog-only kinds: no palette tool (they are reached from the catalog tree), but a view can show them.
  'query-service': 'am-service', 'query-operation': 'lens', model: 'am-object', system: 'am-component',
  enum: 'am-object', 'code-table': 'am-object', 'feature-switch': 'gear', document: 'am-object', transformation: 'flow', 'custom-code': 'gear',
  ui: 'interface', 'ui-shell': 'am-component', mockup: 'interface', 'button-group': 'field',
  url: 'interface', 'dns-domain': 'am-deployment',
  'content-type': 'am-object', 'content-store': 'am-deployment',
  gateway: 'am-gateway', subscription: 'plug', 'event-aggregation': 'flow', notification: 'am-event', process: 'process',
  // ArchiMate elements with no modux concept: `am:<Concept>` → its type icon.
  ...Object.fromEntries(ARCHIMATE_CONCEPTS.map((c) => [archimateKind(c.concept), c.symbol])),
};

const N = (
  id: string, label: string, kind: string, layer: LayerKey,
  x: number, y: number, w: number, h: number,
  extra: Partial<Scene['nodes'][number]> = {},
) => ({
  id, label, kind, symbol: ARCHIMATE_SYMBOL[kind] ?? kind, x, y, w, h,
  fill: LAYER[layer].fill, stroke: LAYER[layer].stroke, ...extra,
});

export const EXAMPLE_SCENE: Scene = {
  nodes: [
    N('ctx-ventas', 'Ventas', 'component', 'context', 40, 40, 420, 300,
      { container: true, collapsible: true }),
    N('agg-pedido', 'Pedido', 'aggregate', 'domain', 70, 110, 160, 66, { parentId: 'ctx-ventas' }),
    N('ent-linea', 'LíneaPedido', 'entity', 'domain', 270, 110, 160, 66, { parentId: 'ctx-ventas' }),
    N('evt-confirmado', 'PedidoConfirmado', 'event', 'event', 70, 220, 200, 62, { parentId: 'ctx-ventas' }),
    N('uc-confirmar', 'ConfirmarPedido', 'usecase', 'behavior', 300, 220, 150, 62, { parentId: 'ctx-ventas' }),

    N('ctx-inventario', 'Inventario', 'component', 'context', 540, 40, 340, 200,
      { container: true, collapsible: true }),
    N('agg-producto', 'Producto', 'aggregate', 'domain', 580, 110, 160, 66, { parentId: 'ctx-inventario' }),

    N('actor-cliente', 'Cliente', 'person', 'behavior', 300, 380, 130, 74),
  ],
  edges: [
    // composition: Pedido ◆— LíneaPedido
    { id: 'e-comp', sourceId: 'agg-pedido', targetId: 'ent-linea', kind: 'composition',
      markerStart: 'diamond', label: 'compone' },
    // assignment: Cliente ●—▶ ConfirmarPedido
    { id: 'e-assign', sourceId: 'actor-cliente', targetId: 'uc-confirmar', kind: 'assignment',
      markerStart: 'ball', markerEnd: 'arrow' },
    // serving: ConfirmarPedido —▷ Pedido
    { id: 'e-serve', sourceId: 'uc-confirmar', targetId: 'agg-pedido', kind: 'serving',
      markerEnd: 'open-arrow', label: 'opera' },
    // triggering: Pedido —▶ PedidoConfirmado
    { id: 'e-trigger', sourceId: 'agg-pedido', targetId: 'evt-confirmado', kind: 'triggering',
      markerEnd: 'arrow', label: 'dispara' },
    // flow (intención, top-down): PedidoConfirmado ⇢ Producto
    { id: 'e-flow', sourceId: 'evt-confirmado', targetId: 'agg-producto', kind: 'flow',
      markerEnd: 'arrow', dashArray: '6 3', dashed: true, nature: 'intent', label: 'notifica' },
  ],
};
