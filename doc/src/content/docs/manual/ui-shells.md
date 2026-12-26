---
title: UI Shells
description: Configuring frontend deployment targets in Modux
---

A **UI Shell** represents a deployable frontend application. It bundles one or more services' UI adapters into a single shell and declares where and how that shell is deployed.

## Creating a UI shell

Add `modux/uiShells/{id}.yaml` with the services it federates (`serviceIds`), the public URL and the deployment target. Or create it from the palette of the [graphical editor](/manual/graphical-editor-guide/). The fields are listed below and in the model's JSON schema — see [Editing the Model](/getting-started/yaml-editing/).

## Configuration

### Basic fields

| Field | Description |
|---|---|
| **Name** | Shell name (PascalCase, e.g. `AdminShell`) |
| **Title** | Application title shown in the browser tab |
| **App variant** | Default navigation variant for the shell (overridden per adapter) |
| **Design system** | The Mateu renderer the shell and its services are drawn with (see below) |
| **Density** | `COMPACT` condenses every screen (see below) |
| **Services** | Services whose UI adapters are bundled into this shell |
| **URL** | Public URL where the shell will be served (e.g. `https://app.example.com`) |

### Design systems

The design system is the Mateu renderer the shell is drawn with: one jar serves one renderer, so
choosing one puts that renderer in the generated poms — the shell's and those of the services it
federates, so a screen looks the same opened in the shell or on its own. A service in no shell gets
the default one.

| Value | Mateu renderer | Notes |
|---|---|---|
| **VAADIN** (default) | `mateu-vaadin` | Clean and simple; the original Mateu frontend |
| **ORACLE_REDWOOD** | `mateu-redwood` | Oracle Redwood on Visual Builder; JET and its components load from Oracle's CDN at run time |
| **SALESFORCE_SLDS** | `mateu-slds` | Salesforce Lightning Design System (preview in Mateu) |
| **SAP_UI5** / **SAP_FIORI** | `mateu-ui5` | UI5 Web Components following the Fiori guidelines (preview in Mateu) |
| **GITHUB_PRIMER** | `mateu-primer` | GitHub Primer (preview in Mateu) |
| **RED_HAT**, **CUSTOM** | `mateu-vaadin` | Mateu has no renderer for them: the shell falls back to Vaadin |

Generated projects use the Mateu release modux pins (3.3.3), from Maven Central.

### Density

`density: COMPACT` condenses every screen of the shell — the menu and header, forms and listings —
with the compact preset of its design system (Mateu's `@App(density = Density.COMPACT)`). Leave it
out for the ordinary density.

### Deployment type

| Type | Description |
|---|---|
| **CDN** | Deploy to a CDN provider (e.g. Netlify, Cloudflare Pages) |
| **BUCKET** | Deploy to an object storage bucket (e.g. AWS S3, GCS) |
| **MICROSERVICE** | Deploy as a Spring Boot microservice |

### CDN deployment

| Field | Description |
|---|---|
| **CDN provider** | Provider name (e.g. `netlify`, `cloudflare`) |
| **CDN site id** | Site identifier in the CDN provider |

### Bucket deployment

| Field | Description |
|---|---|
| **Bucket provider** | Cloud provider (e.g. `aws`, `gcp`, `azure`) |
| **Bucket name** | Name of the storage bucket |
| **Bucket region** | Cloud region where the bucket lives |

### Microservice deployment

| Field | Description |
|---|---|
| **Deployment service** | The service that will host and serve the frontend assets |

## What gets generated

Depending on the deployment type, Modux generates:

- **CDN / Bucket** — build and deploy scripts configured for the chosen provider, with the public URL baked in
- **Microservice** — a Spring Boot application that serves the frontend as static assets, wired to the selected service

All deployment types include environment-specific configuration for the public URL.
