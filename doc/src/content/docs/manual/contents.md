---
title: Contents (files, images, videos)
description: Fields that hold a file, who sees each one, links that expire, and where each environment keeps them
---

A **content** is a file a row holds: a signed contract, a photo, a training video. The model says
what kinds there are, who sees them and how they are shared. Where they are kept is a matter of each
environment, and what the user gets is the same everywhere.

```yaml
contentTypes:
- id: ct-signed-contract
  name: Signed contract
  boundedContextId: bc-fleet
  contentStoreId: cs-documents         # none = the default store, «contents»
  accept: [application/pdf]            # media types (video/*) or extensions (.pdf)
  maxBytes: 20971520                   # none = 100 MB
  access: {roleIds: [role-manager, role-clerk], groups: [audit]}
  sharing: {roleIds: [role-manager], maxDuration: P7D, maxUses: 3}
contentStores:
- {id: cs-documents, name: Documents}
models:
- id: model-contract
  name: Contract
  fields:
  - {id: f-signed, name: signed, basicType: true, type: file, contentTypeId: ct-signed-contract}
```

The field is uploaded and opened from the generated screen. A `file` field **without**
`contentTypeId` stays what it was: a plain text. Contents need a row to belong to, so a field of an
event-sourced aggregate cannot hold one (`modux:validate` says so).

In a view, a content type is joined with the model (or the aggregate) that holds it and with its store.

## Who sees a content

1. **By default**, whoever reaches the row that holds it — its [scope and access policies](/manual/scopes/) —
   and matches the type's `access`: any of its roles, groups, permissions or scopes. Without
   `access`, reaching the row is enough.
2. **With an access list of its own**, whoever is on it. The list replaces the type's rule for that
   one content. Roles, groups and permissions count within the row's scope; to reach outside it, name
   the user or the other scope. The roles in `sharing.roleIds` keep managing it, so nobody locks
   themselves out.
3. **With a link**, whoever has it, while it is valid.

Everybody else gets a 404, the same as for a content that does not exist.

Groups and permissions come from the identity provider, in the `groups` and `permissions` claims. For
the scaffold users they are configuration: `modux.content.groups.<user>` and
`modux.content.permissions.<user>`. Names with a `,` or a `|` are ignored.

## Sharing

`sharing` is what makes a type shareable. Its `maxDuration` (ISO-8601) and `maxUses` are ceilings,
and what a link gets when it asks for nothing. There is no screen for this yet, only the API, under
`/contents/<context>`:

| Request | What it does |
|---|---|
| `GET /{id}` | The file. `?download=true` to save it. Byte ranges work, so videos can be searched |
| `GET /{id}/access` | Its access list, or `inherited: true` |
| `PUT /{id}/access` | `[{"kind": "GROUP", "value": "audit"}]` — `USER`, `ROLE`, `GROUP`, `PERMISSION`, `SCOPE` |
| `DELETE /{id}/access` | Back to its type's rule |
| `POST /{id}/links` | `{"duration": "PT1H", "maxUses": 1}`, both optional. The only time the address is shown |
| `GET /{id}/links` | Who created each link, until when, how many times it was used |
| `DELETE /{id}/links/{linkId}` | Revokes it |

A link may expire, run out of uses, both or neither. One with a number of uses opens a page with a
button, and only the button spends a use: chat previews and mail scanners open links on their own.
If that download breaks off, the use is spent.

## Where they are kept

Any S3-compatible store. In local development `up.sh` starts one (SeaweedFS). Each environment says
what stands behind each store:

```yaml
environments:
- environment: PROD
  contentStores:
  - {contentStoreId: cs-documents, provider: S3, mode: PROVIDED, bucket: acme-documents,
     region: fsn1, endpoint: https://fsn1.your-objectstorage.com}
```

| `mode` | What it is | Keys |
|---|---|---|
| `PROVIDED` | The provider's. The bucket must exist | Secret `<project>-content-<store>`; the deploy stops and says how to create it |
| `DEPLOYED`, or a store not listed | Installed with the system | Created by the deploy, once |

The installed store is one copy on one volume: fine for development. In production `modux:validate`
warns about it unless the environment has a [`backup`](/manual/deploying/#copies-of-the-data). Keys never go in the model.

By default files travel through the service. With a `publicEndpoint`, browsers are sent to the store
with a signed address: 5 minutes, 4 hours for audio and video. It is faster, but an address already
handed out keeps working until it expires, even if access is withdrawn or the link revoked. Links with
a number of uses always travel through the service.

## Limits

- Only the screens of an aggregate upload; a use case's own form does not.
- Uploads travel through the service.
- Videos are served as they were uploaded: no conversion, no adaptive quality (HLS).
- Azure Blob and Google Cloud Storage are not supported.
- Files that run code in the browser (HTML, SVG) are only downloaded.
- Deleting the row, or replacing the file, deletes the content shortly after
  (`modux.content.cleanup-delay`, a minute). Uploads never saved go after a day.
