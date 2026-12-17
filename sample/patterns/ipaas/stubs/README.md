# Sistemas externos simulados (WireMock)

Los tres sistemas con los que habla el servicio `Integraciones` se simulan con un
solo contenedor de WireMock (`../docker-compose.stubs.yml`), un prefijo de URL por
sistema. El overlay apunta la `baseUrl` de cada gateway a su prefijo
(`MODUX_GATEWAY_*_BASEURL`).

| Fichero | Sistema | Rutas | Comportamiento |
|---|---|---|---|
| `mappings/hoteles.json` | Proveedor de hoteles | `POST /hoteles/holds`, `POST /hoteles/holds/release` | El bloqueo contesta `{"holdId": "HOLD-<ref>"}` (plantilla sobre el cuerpo). |
| `mappings/erp.json` | ERP contable | `POST /erp/invoices`, `POST /erp/invoices/void` | Registra y anula facturas; siempre bien. |
| `mappings/crm.json` | CRM | `POST /crm/interactions` | Falla con 500 si el `contactEmail` contiene «falla»: es lo que dispara la compensación. |

Levantarlo sobre el proyecto generado:

```sh
IPAAS_STUBS=<ruta>/sample/patterns/ipaas/stubs \
  docker compose -f docker-compose.yml -f <ruta>/sample/patterns/ipaas/docker-compose.stubs.yml up -d
```

Lo que han recibido los sistemas externos (para comprobar la traducción de cada ACL):

```sh
curl -s http://localhost:9090/__admin/requests
```

`../e2e.sh` hace todo esto y comprueba los dos caminos.
