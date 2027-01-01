<#assign types = {"string":"NonBlank", "integer":"Int32", "bool":"StrictBool"}>
<#macro nestedRecords fields owner>
<#list fields as field>
<#if field.type == "children" || field.type == "object">
<#local path = owner + "_" + field.name>
<@nestedRecords fields=field.fields owner=path/>
${path} = TypedDict("${path}", {
<#list field.fields as part>
    "${part.name}": <#if part.type == "children">Annotated[list[${path}_${part.name}], Field(min_length=1, max_length=100)]<#elseif part.type == "object">${path}_${part.name}<#else>${types[part.type]}</#if>,
</#list>
})
with_config(extra="forbid")(${path})
</#if>
</#list>
</#macro>
import os
<#if ops[0].rule!false>
from copy import deepcopy
</#if>
from importlib import import_module
from typing import Annotated

<#if durable??>
import psycopg
from psycopg.types.json import Jsonb
</#if>
import uvicorn
from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import Field, StrictBool, StrictStr, TypeAdapter, with_config
from typing_extensions import TypedDict

<#if protectedApi>
from modux_access import permit

</#if>
<#if durable??>
# Called after Pydantic has checked all types and bounded the depth and list lengths.
# All lists in a durable command are owned collections, keyed independently per parent.
def valid_tree(value) -> bool:
    if isinstance(value, dict):
        return all(valid_tree(member) for member in value.values())
    if isinstance(value, list):
        return len({item["id"] for item in value}) == len(value) and all(valid_tree(item) for item in value)
    return not isinstance(value, str) or chr(0) not in value


</#if>
app = FastAPI()
NonBlank = Annotated[str, Field(strict=True, pattern=r"\S")]
Int32 = Annotated[int, Field(strict=True, ge=-2147483648, le=2147483647)]


@app.middleware("http")
async def prevent_storage(request: Request, call_next):
    response = await call_next(request)
    response.headers["Cache-Control"] = "no-store"
    return response


@app.exception_handler(RequestValidationError)
async def invalid_request(request: Request, error: RequestValidationError):
    return JSONResponse(status_code=400, content={"detail": "Invalid request"})

<#list ops as op>

<@nestedRecords fields=op.inputs owner=op.name/>
${op.name}Request = TypedDict("${op.name}Request", {
<#list op.inputs as field>
    "${field.name}": <#if field.type == "children">Annotated[list[${op.name}_${field.name}], Field(min_length=1, max_length=100)]<#elseif field.type == "object">${op.name}_${field.name}<#else>${types[field.type]}</#if>,
</#list>
})
with_config(extra="forbid")(${op.name}Request)
${op.name}Response = TypedDict("${op.name}Response", {
<#list op.outputs as field>
    "${field.name}": <#if field.type == "string">StrictStr<#else>${types[field.type]}</#if>,
</#list>
})
<#if op.custom || op.durable??>
with_config(extra="forbid")(${op.name}Response)
validate_${op.name} = TypeAdapter(${op.name}Response).validate_python
</#if>
<#if op.rule!false>
check_${op.name} = import_module("${slug?j_string}-custom.${profile?j_string}.rules.${op.name}").check
</#if>
<#if op.custom>
handle_${op.name} = import_module("${slug?j_string}-custom.${profile?j_string}.${op.name}").handle
</#if>


@app.post("${op.route?j_string}")
def post_${op.name}(request: ${op.name}Request<#if op.access?has_content>, http: Request</#if>) -> ${op.name}Response:
<#if op.access?has_content>
    permit(http, "${op.access.context}", "${op.access.permission}", <#if op.access.scopeField == "*">None<#else>request["${op.access.scopeField}"]</#if>)
</#if>
<#if op.durable??>
    if not valid_tree(request):
        raise HTTPException(status_code=400, detail="Invalid request")
<#if op.rule!false>
    rule_status = 200
    try:
        for rule_id in [<#list op.ruleNames as id>"${id?j_string}"<#sep>, </#sep></#list>]:
            decision = check_${op.name}(rule_id, deepcopy(request))
            if decision is not True:
                rule_status = 501 if decision is None else 422 if decision is False else 500
                break
    except Exception:
        rule_status = 500
</#if>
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
            row = connection.execute("SELECT ${durable.namespace}.submit<#if op.rule!false>_checked</#if>(CAST(%s AS jsonb), '${durable.contract}'<#if op.rule!false>, %s::integer</#if>)", (Jsonb(request),<#if op.rule!false> rule_status</#if>)).fetchone()
            if row is None:
                raise ValueError()
<#if op.rule!false>
            if row[0] is None and rule_status != 200:
                detail = {501: "Rule not implemented", 422: "Rule rejected", 500: "Rule evaluation failed"}
                return JSONResponse(status_code=rule_status, content={"detail": detail[rule_status]})
</#if>
            result = validate_${op.name}(row[0], strict=True)
            if result["id"] != request["id"] or result["status"] not in ("accepted", "pending", "conflict", "invalid"):
                raise ValueError()
            return result
    except Exception:
        raise HTTPException(status_code=500, detail="Persistence unavailable") from None
<#elseif op.custom>
    try:
        result = handle_${op.name}(request)
        if result is not None:
            return validate_${op.name}(result, strict=True)
    except Exception:
        raise HTTPException(status_code=500, detail="Invalid custom response") from None
    raise HTTPException(status_code=501, detail="Implementation pending")
<#else>
    return {
<#list op.bindings as binding>
        "${binding.target}": <#if binding.template>"${binding.prefix?j_string}" + request["${binding.source}"] + "${binding.suffix?j_string}"<#else>request["${binding.source}"]</#if>,
</#list>
    }
</#if>

<#if (durable.childEdits)!false>
<#include "edit.py.ftl">
</#if>
</#list>

if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=int(os.environ.get("PORT", "${port?j_string}")))
