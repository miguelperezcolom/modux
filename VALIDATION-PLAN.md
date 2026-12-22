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
   working app, size of a minimal spec).

The systems themselves are private exercises; what ships is the improvements to the tools.

The vision this plan validates is described in the docs: [Vision — one model, every projection](doc/src/content/docs/getting-started/vision.md).
