---
title: Protect portable HTTP data
description: Keep field classifications through mappings, require permission checks for classified responses and check cache directives.
---

The [portable profiles](/manual/portable-runtime-parity/) share a flat HTTP contract. They support Quarkus, Micronaut, ASP.NET Core, Axum, FastAPI and Fastify. Their generated handlers send `Cache-Control: no-store` on successful responses and on the documented validation, authorization and hook errors. This default also covers fields that have yet to be classified.

## Review a mapping

1. Set **Data classification** on each input and output in the model editor. Review unmarked fields too. The generator treats missing labels as `NONE`.
2. Follow the data through each mapping. Copying an email into a greeting leaves it personal. If the input is `PII`, choose `PII` or `SENSITIVE` for the output. If the input is `SENSITIVE`, choose `SENSITIVE`. Direct copies and templates enforce the same rule.
3. For an operation with classified output, choose FastAPI or Fastify and declare a supported [Modux Access permission](/manual/portable-runtime-parity/). Public operations cannot return a field marked `PII` or `SENSITIVE`. The other four portable profiles currently only support public operations and will reject this model before writing files.
4. Regenerate. Check `x-modux-classification` on the OpenAPI request and response properties and review the permission and scope. Inspect each custom hook, including any AI proposal. The planner cannot infer what a hook writes to a field or log. The proposal prompt tells the assistant to leave a conflicting hook pending. Changing a field classification marks existing proposals as stale for review.

A public contact form may accept personal input and return an unclassified acknowledgement. An operation that returns the contact details needs a permission. Use opaque identifiers for scope and check who is entitled to see each record. A permission on an operation alone cannot prove ownership of every returned row.

## Test the deployed boundary

Run `sample/portable/verify.py` and `verify_outputs.py` for the six HTTP profiles. The access fixture in `verify_access.py` includes a classified mapping and checks allowed and denied responses on FastAPI and Fastify. See the [runtime test setup](/manual/portable-runtime-parity/) for prerequisites.

Check the same header through the gateway. Configure TLS, logging policy, body capture and retention for each deployment. Generated Java and C# request and response records redact their default string representation. Serializers, structured logs and explicit field access can still include the values.

These profiles reject event storage, broker subscriptions and transactional outbox settings. Review [Spring Boot event protection](/manual/data-protection/) separately. Apply database encryption, deletion and backup policies to storage opened by custom code.
