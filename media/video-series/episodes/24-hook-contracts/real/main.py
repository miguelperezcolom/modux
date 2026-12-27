import os
from importlib import import_module
from typing import Annotated

import uvicorn
from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import Field, StrictBool, StrictStr, TypeAdapter, with_config
from typing_extensions import TypedDict

app = FastAPI()
NonBlank = Annotated[str, Field(strict=True, pattern=r"\S")]
Int32 = Annotated[int, Field(strict=True, ge=-2147483648, le=2147483647)]


@app.exception_handler(RequestValidationError)
async def invalid_request(request: Request, error: RequestValidationError):
    return JSONResponse(status_code=400, content={"detail": "Invalid request"})


FormatItemRequest = TypedDict("FormatItemRequest", {
    "label": NonBlank,
    "count": Int32,
    "active": StrictBool,
})
with_config(extra="forbid")(FormatItemRequest)
FormatItemResponse = TypedDict("FormatItemResponse", {
    "title": StrictStr,
    "total": Int32,
    "enabled": StrictBool,
})


@app.post("/v1/format")
def post_FormatItem(request: FormatItemRequest) -> FormatItemResponse:
    return {
        "title": "Item: " + request["label"] + "!",
        "total": request["count"],
        "enabled": request["active"],
    }


GreetRequest = TypedDict("GreetRequest", {
    "name": NonBlank,
})
with_config(extra="forbid")(GreetRequest)
GreetResponse = TypedDict("GreetResponse", {
    "message": StrictStr,
})
with_config(extra="forbid")(GreetResponse)
validate_Greet = TypeAdapter(GreetResponse).validate_python
handle_Greet = import_module("demo-custom.python-fastapi.Greet").handle


@app.post("/v1/greet")
def post_Greet(request: GreetRequest) -> GreetResponse:
    try:
        result = handle_Greet(request)
        if result is not None:
            return validate_Greet(result, strict=True)
    except Exception:
        raise HTTPException(status_code=500, detail="Invalid custom response") from None
    raise HTTPException(status_code=501, detail="Implementation pending")


if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=int(os.environ.get("PORT", "18101")))
