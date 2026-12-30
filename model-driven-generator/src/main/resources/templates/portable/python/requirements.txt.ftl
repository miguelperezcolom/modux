fastapi==0.168.5
pydantic==2.14.4
typing-extensions==4.16.0
uvicorn==0.58.0
<#if durable??>
psycopg[binary]==3.2.9
</#if>
<#if protectedApi>
PyJWT[crypto]==2.15.1
</#if>
