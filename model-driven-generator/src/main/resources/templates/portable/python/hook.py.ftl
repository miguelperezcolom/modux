from __future__ import annotations

from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from main import ${op.name}Request, ${op.name}Response


def handle(request: ${op.name}Request) -> ${op.name}Response | None:
    """Return a response to implement this operation. None produces HTTP 501."""
    return None
