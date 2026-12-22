/** Kinds a view can hold that no code comes out of; the same list as `NotGeneratedRules`, which says it when validating. */
export const NOT_GENERATED = new Set(['etl-flow', 'document', 'transformation', 'button-group', 'custom-code', 'mcp-gateway']);
export const generatesNothing = (kind: string, renameType?: string): boolean => NOT_GENERATED.has(kind) || renameType === 'application-event';
