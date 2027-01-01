@app.patch("${op.route?j_string}")
def patch_${op.name}(request: dict<#if op.access?has_content>, http: Request</#if>) -> ${op.name}Response:
    import json
    if not isinstance(request.get("id"), str):
        raise HTTPException(status_code=400, detail="Invalid request")
<#if op.access?has_content>
    if not isinstance(request.get("tenant"), str):
        raise HTTPException(status_code=400, detail="Invalid request")
    permit(http, "${op.access.context}", "${op.access.permission}", request["tenant"])
</#if>
    try:
        wire = json.dumps(request, allow_nan=False)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid request") from None
    try:
        if os.environ["PGHOST"] != "127.0.0.1" or not all(
            os.environ[name].strip() for name in ("PGDATABASE", "PGUSER", "PGPASSWORD")
        ):
            raise ValueError()
        port = int(os.environ["PGPORT"])
        if not 1 <= port <= 65535:
            raise ValueError()
        with psycopg.connect(host="127.0.0.1", hostaddr="127.0.0.1", port=port,
                             dbname=os.environ["PGDATABASE"], user=os.environ["PGUSER"],
                             password=os.environ["PGPASSWORD"], connect_timeout=5, autocommit=True,
                             options="-c statement_timeout=10000") as connection:
            prepared = connection.execute(
                "SELECT ${durable.namespace}.prepare_edit(%s, '${durable.contract}')", (wire,)).fetchone()[0]
            if "bad" in prepared:
                return JSONResponse(status_code=400, content={"detail": "Invalid request"})
            if "receipt" in prepared:
                value = prepared["receipt"]
            else:
                candidate = prepared["candidate"]
                status = 200
<#if op.rule!false>
                try:
                    for rule_id in [<#list op.ruleNames as id>"${id?j_string}"<#sep>, </#sep></#list>]:
                        decision = check_${op.name}(rule_id, deepcopy(candidate))
                        if decision is not True:
                            status = 501 if decision is None else 422 if decision is False else 500
                            break
                except Exception:
                    status = 500
</#if>
                value = connection.execute(
                    "SELECT ${durable.namespace}.submit_edit(%s, '${durable.contract}', %s, %s::integer)",
                    (wire, Jsonb(candidate), status)).fetchone()[0]
                if value is None and status != 200:
                    detail = {501: "Rule not implemented", 422: "Rule rejected", 500: "Rule evaluation failed"}
                    return JSONResponse(status_code=status, content={"detail": detail[status]})
            result = validate_${op.name}(value, strict=True)
            if result["id"] != request["id"] or result["status"] not in ("accepted", "pending", "conflict", "invalid"):
                raise ValueError()
            return result
    except Exception:
        raise HTTPException(status_code=500, detail="Persistence unavailable") from None
