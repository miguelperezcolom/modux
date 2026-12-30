/**
 * The model's file system, as seen from inside an IDE.
 *
 * Reads go straight through to the host. Writes and deletes are queued and sent
 * as one batch on `commit()` — not to save round trips, but because the IDE
 * turns one batch into one undo step, and one editor gesture should undo once.
 */

import { parse } from 'yaml';
import { normalize } from '../store/store.js';
import type { FileSystem } from '../store/tree.js';
import { t } from '../i18n/index.js';

/** What the IDE exposes on the page. Requests are plain JSON, replies are values. */
export interface Bridge {
  (request: Record<string, unknown>): Promise<unknown>;
}

export interface IdeFileSystem extends FileSystem {
  /** Send everything queued so far as a single undoable edit. */
  commit(): Promise<void>;
  /** Buffer one edit until all its files serialize and the live edit succeeds. */
  stage(edit: (target: FileSystem) => Promise<void>): Promise<void>;
  /** How many file operations are waiting. */
  pending(): number;
}

/**
 * Where another project's model is on this machine, or null when it cannot be found.
 *
 * The coordinate travels with the model (§4.7); turning it into a place on disk is I/O and
 * machine-specific, so the host answers it. Not finding it is an answer, not a failure: the
 * reference's snapshot is what generation reads, and losing sight of the source does not
 * invalidate it — only refreshing it becomes impossible.
 */
export async function resolveProject(
  bridge: Bridge, coordinate: { gitUrl?: string; path?: string },
): Promise<string | null> {
  const root = await bridge({ op: 'resolveProject', ...coordinate });
  return typeof root === 'string' && root ? root : null;
}

/**
 * A read-only view of ANOTHER project's model.
 *
 * Read-only is structural, not a promise: there is no write operation that takes a root, so
 * writing outside the open model is not something this can express.
 */
export function readOnlyFileSystem(bridge: Bridge, root: string): FileSystem {
  const refuse = () => {
    throw new Error(t('hosts.ideFs.readOnlyReference'));
  };
  return {
    list: async (dir) => (await bridge({ op: 'list', path: dir, root })) as string[],
    listDirs: async (dir) => (await bridge({ op: 'listDirs', path: dir, root })) as string[],
    read: async (path) => (await bridge({ op: 'read', path, root })) as string,
    exists: async (path) => (await bridge({ op: 'exists', path, root })) as boolean,
    write: refuse,
    delete: refuse,
  };
}

/**
 * The view document the editor is opened on (§12): its raw YAML text. Separate from the catalog
 * file system — the document is one file, read and written on its own, not part of the tree.
 */
export async function readView(bridge: Bridge): Promise<string> {
  return (await bridge({ op: 'readView' })) as string;
}

/** An element as its file says it right now. IntelliJ answers `read` from a cache unless it is told not to. */
export async function readFresh(bridge: Bridge, path: string): Promise<unknown> {
  if (!await bridge({ op: 'exists', path, fresh: true })) return undefined;
  const said = normalize(parse((await bridge({ op: 'read', path })) as string)) as { id?: string } | null;
  return said?.id ? said : undefined;
}

/** What is read next is what the disk has, also in the IDE that keeps a copy. */
export async function refreshed(bridge: Bridge): Promise<void> {
  await bridge({ op: 'listDirs', path: '', fresh: true });
}

/** A view of the project, as the analysis needs it. */
export interface ViewDocument {
  path: string;
  /** Its file, from the folder of the project: how an HLA names it. */
  file: string;
  viewId?: string;
  name: string;
  memberIds: string[];
}

/** Every view of the project; one that cannot be read is left out. */
export async function listViews(bridge: Bridge): Promise<ViewDocument[]> {
  const files = (await bridge({ op: 'listViews' })) as { path: string; file?: string; content: string }[];
  return files.flatMap(({ path, file: named, content }) => {
    try {
      const doc = parse(content) as { name?: string; viewId?: string; memberIds?: unknown } | null;
      const file = path.slice(path.lastIndexOf('/') + 1).replace(/\.modux-view\.yaml$/, '');
      return [{ path, file: named ?? path, viewId: doc?.viewId, name: doc?.name || doc?.viewId || file, memberIds: Array.isArray(doc?.memberIds) ? doc!.memberIds.map(String) : [] }];
    } catch { return []; }
  }).sort((a, b) => a.name.localeCompare(b.name));
}

/** Overwrite the view document. Its own undo step, apart from a catalog edit. */
export async function writeView(bridge: Bridge, content: string): Promise<void> {
  await bridge({ op: 'writeView', content });
}

/** The file of the view being edited, from the folder of the project: how an HLA names it. */
export async function viewFile(bridge: Bridge): Promise<string> {
  return (await bridge({ op: 'viewFile' })) as string;
}

/** Its image, next to it: `x.modux-view.svg`. */
export async function writeViewImage(bridge: Bridge, content: string): Promise<void> {
  await bridge({ op: 'writeViewImage', content });
}

/** The view as a page of its own, next to it (`x.modux-view.html`), and shown in the browser. */
export async function writeViewPage(bridge: Bridge, content: string): Promise<void> {
  await bridge({ op: 'writeViewPage', content });
}

/** The bridge the IDE injected, or null when running outside one. */
export function hostBridge(): Bridge | null {
  const bridge = (globalThis as { moduxBridge?: Bridge }).moduxBridge;
  return typeof bridge === 'function' ? bridge : null;
}

export function ideFileSystem(bridge: Bridge): IdeFileSystem {
  const writes = new Map<string, string>();
  const deletes = new Set<string>();

  const queued = (path: string) => writes.has(path);

  return {
    async list(dir) {
      const names = (await bridge({ op: 'list', path: dir })) as string[];
      const queuedHere = [...writes.keys()]
        .filter((p) => p.startsWith(`${dir}/`) && !p.slice(dir.length + 1).includes('/'))
        .map((p) => p.slice(dir.length + 1));
      const deletedHere = new Set([...deletes].map((p) => p.slice(p.lastIndexOf('/') + 1)));
      return [...new Set([...names, ...queuedHere])].filter((n) => !deletedHere.has(`${dir}/${n}`.slice(dir.length + 1)));
    },

    listDirs: async (dir) => (await bridge({ op: 'listDirs', path: dir })) as string[],

    async read(path) {
      // an uncommitted write is what this file says now
      const queuedContent = writes.get(path);
      if (queuedContent !== undefined) return queuedContent;
      return (await bridge({ op: 'read', path })) as string;
    },

    async write(path, content) {
      writes.set(path, content);
      deletes.delete(path);
    },

    async delete(path) {
      writes.delete(path);
      deletes.add(path);
    },

    async exists(path) {
      if (deletes.has(path)) return false;
      if (queued(path)) return true;
      return (await bridge({ op: 'exists', path })) as boolean;
    },

    pending() {
      return writes.size + deletes.size;
    },

    async stage(edit) {
      const changes = new Map<string, string | null>();
      await edit({
        ...this,
        write: async (path, content) => { changes.set(path, content); },
        delete: async path => { changes.set(path, null); },
      });
      for (const [path, content] of changes) {
        if (content === null) {
          writes.delete(path);
          deletes.add(path);
        } else {
          writes.set(path, content);
          deletes.delete(path);
        }
      }
    },

    async commit() {
      if (!writes.size && !deletes.size) return;
      const batch = {
        op: 'flush',
        writes: [...writes].map(([path, content]) => ({ path, content })),
        deletes: [...deletes],
      };
      writes.clear();
      deletes.clear();
      try {
        await bridge(batch);
      } catch (error) {
        // Keep the failed batch for Save, but never overwrite an edit queued while waiting.
        for (const { path, content } of batch.writes)
          if (!writes.has(path) && !deletes.has(path)) writes.set(path,content);
        for (const path of batch.deletes)
          if (!writes.has(path) && !deletes.has(path)) deletes.add(path);
        throw error;
      }
    },
  };
}
