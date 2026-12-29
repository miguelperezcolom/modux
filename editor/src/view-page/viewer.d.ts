/** What an exported view knows of what it draws. */
export interface PageNode { id: string; name: string; kind: string; text?: string; parent?: string }
/** `both`: a line without an arrow. */
export interface PageEdge { id: string; from: string; to: string; says: string; both?: boolean }
export interface PageView { nodes: PageNode[]; edges: PageEdge[] }

export function inside(nodes: PageNode[], id: string): Set<string>;
export function follow(view: PageView, id: string, way: 'near' | 'before' | 'after'): { nodes: Set<string>; edges: Set<string> };
export function route(view: PageView, a: string, b: string): { nodes: string[]; edges: string[]; way: 'after' | 'before' | 'any' } | null;
