from __future__ import annotations

from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from main import GreetRequest, GreetResponse


def handle(request: GreetRequest) -> GreetResponse | None:
    """Return a response to implement this operation. None produces HTTP 501."""
    return {"message": "Hello " + request["name"]}
