// Developer-owned. Keep checks pure and deterministic. Return None for unknown rule IDs.
pub fn check(rule_id: &str, candidate: &serde_json::Value) -> Option<bool> {
    let _ = (rule_id, candidate);
    None
}
