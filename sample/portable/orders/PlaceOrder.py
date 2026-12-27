from __future__ import annotations

import os
from typing import TYPE_CHECKING

import psycopg

if TYPE_CHECKING:
    from main import PlaceOrderRequest, PlaceOrderResponse


def handle(request: PlaceOrderRequest) -> PlaceOrderResponse:
    with psycopg.connect(os.environ["ORDERS_DATABASE_URL"]) as connection:
        outcome, = connection.execute(
            "SELECT place_order(%s, %s)", (request["orderId"], request["quantity"])
        ).fetchone()
    return {"orderId": request["orderId"], "outcome": outcome}
