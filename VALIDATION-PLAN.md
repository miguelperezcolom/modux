# Validation plan: complete business systems built with Modux

Goal: prove that Modux (with Mateu for the UI and EventConductor for long-running processes) can build complete
enterprise systems mostly from the spec, and find what is missing.

## Method (for each system)
1. Functional inventory of the target domain (screens, entities, rules, processes).
2. Gap analysis of Modux, Mateu and EventConductor against it; fix the gaps in the tools first (public repos, generic
   examples, docs and tests in the same PR).
3. Build the system mostly as a Modux spec, phase by phase.
4. Measure per phase: spec lines vs hand-written code, gaps found and fixed, screens judged on information
   architecture, UX and graphic design.

## Systems
1. A hotel property management system: reservations, rates and availability, allotments/blocks, front desk,
   housekeeping, cashiering and folios, end of day, interfaces, reports.
2. A destination management (incoming tourism) back office: bookings with services, contracts, rates, allotments,
   stop sales, transfer calendar. Built by hand first as the reference, then redone from a spec and compared.
3. A travel product/booking platform of the same family, same approach.
4. Then smaller, simpler use cases, to check Modux does not impose complexity where none is needed (time to a
   working app, size of a minimal spec): a hello world, a calculator, a task manager, then small apps such as
   restaurant bookings, a sports club, a small CRM, an issue tracker.

The systems themselves are private exercises; what ships is the improvements to the tools.

## After the systems: more target stacks
The model is language-neutral, so a target stack is another set of templates, chosen per service (services talk over
REST and events; EventConductor workers can be remote). Prerequisites: no embedded code in the model (neutral mapping
expressions) and one shared conformance suite run against the generated service in every stack.
Order, cheapest first: Quarkus and Micronaut (same JVM) → C# (Mateu already has a .NET backend for the UI) → Go and
Rust (domain and APIs first; UI needs a Mateu backend in that language or API-only services). WebAssembly for rules
that must run the same on server and browser, if useful.

The vision this plan validates is described in the docs: [Vision — one model, every projection](doc/src/content/docs/getting-started/vision.md).
