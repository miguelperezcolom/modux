<#assign protectedApi = false><#list ops as operation><#if operation.access?has_content><#assign protectedApi = true></#if></#list>
fastapi==0.168.5
pydantic==2.14.4
typing-extensions==4.16.0
uvicorn==0.58.0
<#if protectedApi>
PyJWT[crypto]==2.15.1
</#if>
