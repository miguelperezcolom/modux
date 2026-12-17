import { t as I, i as $, p as v, r as E, l as M, f as k, w as N, s as B, h as T } from "./ide-fs-3vKlOdFE.js";
const S = {
  system: { w: 240, h: 120 },
  boundedContext: { w: 160, h: 60 },
  externalSystem: { w: 160, h: 60 },
  actor: { w: 40, h: 70 }
}, x = "html=1;outlineConnect=0;whiteSpace=wrap;shape=mxgraph.archimate3.application;", O = {
  system: `${x}appType=grouping;archiType=square;dashed=1;fillColor=none;`,
  boundedContext: `${x}appType=comp;archiType=square;fillColor=#99ffff;`,
  externalSystem: `${x}appType=comp;archiType=square;fillColor=#EBEBEB;`,
  actor: `${x}appType=actor;archiType=square;fillColor=#ffff99;`
};
function D(t) {
  return /archimate3/.test(t) ? /appType=grouping/.test(t) || /archimate3\.grouping/.test(t) ? "system" : /appType=actor/.test(t) || /appType=role/.test(t) ? "actor" : /appType=comp/.test(t) ? /fillColor=#EBEBEB/i.test(t) ? "externalSystem" : "boundedContext" : /appType=node/.test(t) || /archimate3\.node/.test(t) ? "externalSystem" : null : null;
}
function R(t, r) {
  const e = "html=1;rounded=0;", i = r === "intent" ? "dashed=1;dashPattern=6 4;" : "";
  switch (t) {
    case "composition":
      return e + "startArrow=diamondThin;startFill=1;endArrow=none;" + i;
    case "serving":
      return e + "endArrow=open;endFill=0;" + i;
    case "triggering":
      return e + "endArrow=block;endFill=1;" + i;
    case "realization":
      return e + "endArrow=block;endFill=0;dashed=1;dashPattern=1 1;";
    default:
      return e + "endArrow=classic;" + i;
  }
}
const h = (t) => String(t).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
function F(t) {
  const r = [];
  for (const e of t.nodes) {
    const { w: i, h: s } = { w: e.w || S[e.kind].w, h: e.h || S[e.kind].h };
    r.push(
      `<object id="${h(e.id)}" label="${h(e.name)}" moduxType="${e.kind}" moduxId="${h(e.id)}"><mxCell style="${O[e.kind]}" vertex="1" parent="1"><mxGeometry x="${e.x}" y="${e.y}" width="${i}" height="${s}" as="geometry"/></mxCell></object>`
    );
  }
  for (const e of t.edges) {
    const i = e.nature ? ` moduxNature="${e.nature}"` : "";
    r.push(
      `<object id="${h(e.id)}" moduxType="relation" moduxId="${h(e.id)}" moduxRelType="${h(e.relType)}"${i}><mxCell style="${R(e.relType, e.nature)}" edge="1" parent="1" source="${h(e.sourceId)}" target="${h(e.targetId)}"><mxGeometry relative="1" as="geometry"/></mxCell></object>`
    );
  }
  return `<mxGraphModel dx="800" dy="600" grid="1" gridSize="10" guides="1" tooltips="1" connect="1" arrows="1" fold="1" page="1" pageScale="1" pageWidth="1600" pageHeight="1200" math="0" shadow="0"><root><mxCell id="0"/><mxCell id="1" parent="0"/>${r.join("")}</root></mxGraphModel>`;
}
const W = /* @__PURE__ */ new Set(["system", "boundedContext", "externalSystem", "actor"]);
function _(t, r, e) {
  const i = globalThis.DOMParser;
  if (!i) throw new Error("no DOMParser available — inject happy-dom in node");
  if (/<!DOCTYPE|<!ENTITY/i.test(t)) throw new Error("refusing a diagram that declares a DTD");
  const s = new i().parseFromString(t, "application/xml"), o = [], d = [], f = /* @__PURE__ */ new Map(), m = Array.from(s.getElementsByTagName("mxCell")), y = (c) => {
    const n = c.parentNode;
    return n && n.tagName === "object" ? n : null;
  };
  for (const c of m) {
    if (c.getAttribute("vertex") !== "1") continue;
    const n = y(c), g = c.getAttribute("style") ?? "", p = (n == null ? void 0 : n.getAttribute("moduxType")) ?? "", a = W.has(p) ? p : D(g);
    if (!a) continue;
    const l = (n == null ? void 0 : n.getAttribute("id")) ?? c.getAttribute("id") ?? "", b = (n == null ? void 0 : n.getAttribute("moduxId")) || r();
    f.set(l, b);
    const u = c.getElementsByTagName("mxGeometry")[0];
    o.push({
      id: b,
      name: (n == null ? void 0 : n.getAttribute("label")) ?? c.getAttribute("value") ?? "",
      kind: a,
      x: w(u == null ? void 0 : u.getAttribute("x")),
      y: w(u == null ? void 0 : u.getAttribute("y")),
      w: w(u == null ? void 0 : u.getAttribute("width")),
      h: w(u == null ? void 0 : u.getAttribute("height"))
    });
  }
  for (const c of m) {
    if (c.getAttribute("edge") !== "1") continue;
    const n = y(c), g = f.get(c.getAttribute("source") ?? ""), p = f.get(c.getAttribute("target") ?? "");
    if (!g || !p) continue;
    const a = (n == null ? void 0 : n.getAttribute("moduxRelType")) || P(c.getAttribute("style") ?? ""), l = n == null ? void 0 : n.getAttribute("moduxNature");
    d.push({
      id: (n == null ? void 0 : n.getAttribute("moduxId")) || r(),
      sourceId: g,
      targetId: p,
      relType: a,
      ...l === "intent" || l === "fact" ? { nature: l } : {}
    });
  }
  return { nodes: o, edges: d };
}
function P(t) {
  return /startArrow=diamond/i.test(t) ? "composition" : /endArrow=(block|classicThin)/i.test(t) && /endFill=1/i.test(t) ? "triggering" : (/endArrow=open/i.test(t), "serving");
}
const w = (t) => t == null || t === "" ? 0 : Number(t), q = {
  system: "systems",
  boundedContext: "boundedContexts",
  externalSystem: "externalSystems",
  actor: "roles"
}, A = {
  systems: "system",
  boundedContexts: "boundedContext",
  externalSystems: "externalSystem",
  roles: "actor"
};
function z(t, r) {
  var m, y, c, n, g, p;
  const e = new Set(r.memberIds ?? []), i = ((m = r.geometry) == null ? void 0 : m.nodes) ?? {}, s = ((y = r.geometry) == null ? void 0 : y.sizes) ?? {}, o = [];
  for (const a of Object.keys(A))
    for (const l of t.all(a))
      e.has(l.id) && o.push({
        id: l.id,
        name: String(l.name ?? ""),
        kind: A[a],
        x: ((c = i[l.id]) == null ? void 0 : c.x) ?? 0,
        y: ((n = i[l.id]) == null ? void 0 : n.y) ?? 0,
        w: ((g = s[l.id]) == null ? void 0 : g.width) ?? 0,
        h: ((p = s[l.id]) == null ? void 0 : p.height) ?? 0
      });
  const d = new Set(o.map((a) => a.id)), f = [];
  for (const a of t.all("archimateRelations"))
    !d.has(String(a.sourceId)) || !d.has(String(a.targetId)) || f.push({
      id: a.id,
      sourceId: String(a.sourceId),
      targetId: String(a.targetId),
      relType: String(a.type ?? "association"),
      ...a.nature === "intent" || a.nature === "fact" ? { nature: a.nature } : {}
    });
  return { nodes: o, edges: f };
}
function G(t, r) {
  const e = { createdIds: [], updatedIds: [], newMemberIds: [] };
  for (const s of r.nodes) {
    const o = q[s.kind], d = t.get(o, s.id);
    d ? String(d.name ?? "") !== s.name && (t.patch(o, s.id, { name: s.name }), e.updatedIds.push(s.id)) : (t.put(o, { id: s.id, name: s.name }), e.createdIds.push(s.id), e.newMemberIds.push(s.id));
  }
  const i = /* @__PURE__ */ new Set();
  for (const s of r.edges) {
    i.add(s.id);
    const o = {
      id: s.id,
      sourceId: s.sourceId,
      targetId: s.targetId,
      type: s.relType,
      ...s.nature ? { nature: s.nature } : {}
    }, d = t.get("archimateRelations", s.id);
    (!d || d.sourceId !== o.sourceId || d.targetId !== o.targetId || d.type !== o.type || d.nature !== o.nature) && t.put("archimateRelations", o);
  }
  for (const s of t.all("archimateRelations")) {
    const o = String(s.sourceId), d = String(s.targetId);
    r.nodes.some((m) => m.id === o) && r.nodes.some((m) => m.id === d) && !i.has(s.id) && t.remove("archimateRelations", s.id);
  }
  return e;
}
function K(t, r) {
  const e = {};
  for (const i of t.nodes) e[i.id] = { x: Math.round(i.x), y: Math.round(i.y) };
  return { ...r, nodes: e };
}
const C = "", H = "./drawio/index.html?embed=1&proto=json&ui=min&spin=1&stealth=1&offline=1&modified=unsavedChanges&noSaveBtn=1&saveAndExit=0&noExitBtn=1&picker=0";
class U {
  constructor() {
    this.doc = {}, this.ready = !1, this.saving = !1;
  }
  async start() {
    const r = T();
    if (!r) {
      this.fail(I("hosts.drawio.noBridge"));
      return;
    }
    try {
      this.fs = $(r), this.doc = v(await E(r)) ?? {}, this.store = await M(this.fs, C);
    } catch (e) {
      this.fail(I("hosts.drawio.openModelFailed", { message: Y(e) }));
      return;
    }
    this.iframe = document.createElement("iframe"), this.iframe.id = "drawio", this.iframe.setAttribute("frameborder", "0"), this.iframe.style.cssText = "position:fixed;inset:0;width:100%;height:100%;border:0;", this.iframe.src = H, document.body.appendChild(this.iframe), window.addEventListener("message", (e) => void this.onMessage(e)), window.__moduxSave = () => void this.persist();
  }
  post(r) {
    var e;
    (e = this.iframe.contentWindow) == null || e.postMessage(JSON.stringify(r), "*");
  }
  async onMessage(r) {
    if (r.source !== this.iframe.contentWindow) return;
    let e;
    try {
      e = JSON.parse(String(r.data));
    } catch {
      return;
    }
    switch (e.event) {
      case "init": {
        const i = z(this.store, this.doc);
        this.post({ action: "load", autosave: 1, xml: F(i) }), this.ready = !0;
        break;
      }
      case "autosave":
      case "save":
        this.ready && e.xml && await this.apply(e.xml);
        break;
    }
  }
  /** draw.io XML → model. Parse, land in the store, persist geometry + membership, flush. */
  async apply(r) {
    if (!this.saving) {
      this.saving = !0;
      try {
        const e = _(r, V);
        L(e), G(this.store, e), this.doc.memberIds = this.reconcileMembers(e.nodes.map((i) => i.id)), this.doc.geometry = K(e, this.doc.geometry), await this.persist();
      } catch (e) {
        console.error("modux/drawio: fallo al aplicar", e);
      } finally {
        this.saving = !1;
      }
    }
  }
  /**
   * The view's members after an edit: the strategic nodes now on the canvas, plus any member the
   * draw.io surface never showed (a non-strategic element added from the modux canvas). A strategic
   * node the user deleted in draw.io thus leaves the VIEW — but not the model: a view is a lens, and
   * dropping something from the picture is not deleting it. (Relations, by contrast, are deleted;
   * see the adapter.)
   */
  reconcileMembers(r) {
    const e = ["systems", "boundedContexts", "externalSystems", "roles"], i = (o) => e.some((d) => this.store.has(d, o)), s = (this.doc.memberIds ?? []).filter((o) => !i(o));
    return [.../* @__PURE__ */ new Set([...s, ...r])];
  }
  /** Flush buffered catalog writes + the view document, as one undoable batch. */
  async persist() {
    const r = T();
    r && (await k(this.fs, C, this.store), await N(r, B(this.doc)), await this.fs.commit(), r({ op: "setModified", modified: !1 }));
  }
  fail(r) {
    document.body.innerHTML = `<pre style="padding:16px;font:13px monospace;color:#b85450">${r}</pre>`;
  }
}
function V() {
  var t, r;
  return ((r = (t = globalThis.crypto) == null ? void 0 : t.randomUUID) == null ? void 0 : r.call(t)) ?? `n-${Date.now()}-${Math.floor(Math.random() * 1e6)}`;
}
function L(t) {
  for (const r of t.edges)
    (r.id.startsWith("n-") || r.id.startsWith("mint") || !r.id.startsWith("ar-")) && (r.id = `ar-${r.sourceId}-${r.targetId}-${r.relType}`);
}
const Y = (t) => t instanceof Error ? t.message : String(t);
new U().start();
