{
  "name": "modux-${slug?json_string}",
  "version": "0.1.0",
  "private": true,
  "type": "module",
  "engines": { "node": ">=22" },
  "scripts": {
    "build": "tsc -p tsconfig.json",
    "start": "node dist/main.js"
  },
  "dependencies": {
<#if protectedApi>
    "jose": "6.3.1",
</#if>
    "fastify": "5.12.10"
  },
  "devDependencies": {
    "@types/node": "22.20.8",
    "typescript": "5.9.3"
  }
}
