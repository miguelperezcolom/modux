import pg from "pg";
import type { PlaceOrderRequest, PlaceOrderResponse } from "../../main.js";

const connectionString = process.env.ORDERS_DATABASE_URL;
if (!connectionString) throw new Error("Missing ORDERS_DATABASE_URL");
const pool = new pg.Pool({ connectionString });

export async function handle(request: PlaceOrderRequest): Promise<PlaceOrderResponse> {
  const { rows } = await pool.query<{ outcome: string }>(
    "SELECT place_order($1, $2) AS outcome",
    [request.orderId, request.quantity],
  );
  return { orderId: request.orderId, outcome: rows[0].outcome };
}
