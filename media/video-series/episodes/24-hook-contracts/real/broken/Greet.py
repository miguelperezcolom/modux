from __future__ import annotations

from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from main import GreetRequest, GreetResponse


def handle(request: GreetRequest) -> GreetResponse | None:
    return {
        "message": "Hello " + request["name"],
        "debug": "internal trace",
    }
