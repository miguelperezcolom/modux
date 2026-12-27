// Developer-owned. Return Some(response) when the operation is implemented.
use crate::{${op.name}Request, ${op.name}Response};

pub fn handle(_request: ${op.name}Request) -> Option<${op.name}Response> {
    None
}
