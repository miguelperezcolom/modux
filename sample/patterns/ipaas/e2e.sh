#!/bin/sh
# Prueba de punta a punta del patrón iPaaS: genera el sistema desde el modelo (sin una línea a
# mano: no tiene hooks), lo levanta con los sistemas externos simulados (WireMock) y comprueba
# los dos caminos:
#   1. feliz: bloqueo síncrono en el proveedor; factura (ERP) y aviso (CRM) asíncronos por
#      EventConductor, cada uno traducido por su ACL;
#   2. fallo: el CRM falla para un email con «falla»; EventConductor reintenta, se rinde y
#      compensa la factura (la anula en el ERP).
#
# Uso:  sample/patterns/ipaas/e2e.sh
# Variables:
#   MODUX_JAR       el jar ejecutable de modux (por defecto, el último de model-driven-generator/target)
#   GENERADO        un sistema ya generado desde este modelo (el dibujado con el editor, por ejemplo): no se genera otro
#   OUT             dónde se genera (por defecto, un directorio temporal)
#   PUERTO_RESERVAS, PUERTO_INTEGRACIONES   puertos del host (8081 y 8082 por defecto)
#   PUERTO_CATALOGO, PUERTO_PROCESOS   el catálogo y EventConductor (8099 y 8105 por defecto)
#   PUERTO_STUBS    puerto del host de los sistemas externos simulados (9090 por defecto)
#   KEEP=1          deja el sistema levantado al terminar
#   AGENTE          usuario con el rol AGENTE (por defecto, el de demo que crea el sistema generado en
#                   local: usuario = contraseña = nombre del rol en minúsculas)
set -e

AQUI=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$AQUI/../../.." && pwd)
MODUX_JAR=${MODUX_JAR:-$(ls -t "$REPO"/model-driven-generator/target/model-driven-generator-*-exec.jar 2>/dev/null | head -1)}
OUT=${OUT:-$(mktemp -d)}
PUERTO_RESERVAS=${PUERTO_RESERVAS:-8081}
PUERTO_INTEGRACIONES=${PUERTO_INTEGRACIONES:-8082}
PUERTO_STUBS=${PUERTO_STUBS:-9090}
STUBS=http://localhost:$PUERTO_STUBS
PUERTO_CATALOGO=${PUERTO_CATALOGO:-8099}
PUERTO_PROCESOS=${PUERTO_PROCESOS:-8105}
AGENTE=${AGENTE:-agente}

if [ -n "$GENERADO" ]; then
  SISTEMA=$GENERADO
else
[ -f "$MODUX_JAR" ] || { echo "No encuentro el jar de modux: mvn -f model-driven-generator/pom.xml package -DskipTests"; exit 1; }

echo "==> generando en $OUT"
(cd "$OUT" && MODUX_HOME="$OUT/.modux-home" java -jar "$MODUX_JAR" \
    --modux.model-file="$AQUI/model-driven-store.yaml" --modux.generate=ipaas-reservas \
    --modux.output="$OUT" --server.port=0 > "$OUT/generar.log" 2>&1) \
  || { echo "La generación ha fallado: $OUT/generar.log"; exit 1; }
SISTEMA=$(dirname "$(find "$OUT" -name docker-compose.yml -not -path '*/node_modules/*' | head -1)")
fi

echo "==> compilando"
for s in integraciones reservas idp-catalog; do
  (cd "$SISTEMA/$s" && mvn -q -DskipTests package > "$OUT/compilar-$s.log" 2>&1) \
    || { echo "No compila $s: $OUT/compilar-$s.log"; exit 1; }
done

cat > "$OUT/puertos.yml" <<EOF
services:
  reservas:
    ports: !override
      - "$PUERTO_RESERVAS:8081"
  integraciones:
    ports: !override
      - "$PUERTO_INTEGRACIONES:8082"
  idp-catalog:
    ports: !override
      - "$PUERTO_CATALOGO:8099"
  procesos:
    ports: !override
      - "$PUERTO_PROCESOS:8105"
EOF
compose() {
  (cd "$SISTEMA" && IPAAS_STUBS="$AQUI/stubs" PUERTO_STUBS="$PUERTO_STUBS" docker compose -f docker-compose.yml \
      -f "$AQUI/docker-compose.stubs.yml" -f "$OUT/puertos.yml" "$@")
}

echo "==> levantando (núcleo, ACLs, EventConductor, postgres, kafka, sistemas externos)"
[ "$KEEP" = 1 ] || trap 'compose down -v > /dev/null 2>&1' EXIT
compose up -d --build > "$OUT/levantar.log" 2>&1 || { echo "No arranca: $OUT/levantar.log"; exit 1; }

esperar() {  # esperar <url> : hasta que conteste algo
  i=0; until [ "$(curl -s -o /dev/null -w '%{http_code}' "$1")" != 000 ]; do
    i=$((i+1)); [ $i -gt 300 ] && { echo "No contesta $1"; exit 1; }; sleep 3; done
}
esperar "http://localhost:$PUERTO_RESERVAS/v1/confirmarreserva"
esperar "http://localhost:$PUERTO_INTEGRACIONES/v1/registrarfactura"
esperar "http://localhost:$PUERTO_PROCESOS/actuator/health"
sleep 10   # los consumidores de kafka se unen a su grupo

peticiones() {  # peticiones <trozo de url> <trozo de cuerpo> : cuántas recibieron los sistemas externos
  curl -s "$STUBS/__admin/requests" | python3 -c "
import json,sys
print(sum(1 for r in json.load(sys.stdin)['requests'] if sys.argv[1] in r['request']['url'] and sys.argv[2] in r['request'].get('body','')))" "$1" "$2"
}
esperar_peticion() {  # esperar_peticion <url> <cuerpo> <descripción>
  i=0; until [ "$(peticiones "$1" "$2")" -gt 0 ]; do
    i=$((i+1)); [ $i -gt 40 ] && { echo "FALLO: $3"; exit 1; }; sleep 3; done
  echo "   ok: $3"
}
confirmar() {  # confirmar <localizador> <email>
  curl -s -f -u "$AGENTE:$AGENTE" -X POST "http://localhost:$PUERTO_RESERVAS/v1/confirmarreserva" \
    -H 'Content-Type: application/json' \
    -d "{\"localizador\":\"$1\",\"hotelCodigo\":\"HTL-PMI-07\",\"fechaEntrada\":\"2027-03-10\",\"fechaSalida\":\"2027-03-14\",\"nombreCliente\":\"Ana Ruiz\",\"emailCliente\":\"$2\",\"importe\":540.50}"
}

echo "==> 1. camino feliz"
respuesta=$(confirmar E2E-1 ana@example.com) || { echo "FALLO: ConfirmarReserva no contesta 200"; exit 1; }
echo "$respuesta" | grep -q '"codigoBloqueo":"HOLD-E2E-1"' || { echo "FALLO: sin bloqueo en la respuesta: $respuesta"; exit 1; }
echo "   ok: síncrono — el proveedor bloqueó la habitación (HOLD-E2E-1)"
esperar_peticion /hoteles/holds '"chkIn":"20270310"' "el ACL tradujo las fechas al formato del proveedor"
esperar_peticion /erp/invoices '"amountCents":54050' "asíncrono — EventConductor facturó en el ERP (importe en céntimos)"
esperar_peticion /crm/interactions 'Reserva E2E-1 confirmada' "asíncrono — y después avisó por el CRM"

echo "==> 2. el CRM falla: compensación"
confirmar E2E-2 ana.falla@example.com > /dev/null || { echo "FALLO: ConfirmarReserva no contesta 200"; exit 1; }
esperar_peticion /erp/invoices/void '"docRef":"E2E-2"' "EventConductor compensó: anuló la factura E2E-2"

echo "==> todo bien (consola de EventConductor: http://localhost:$PUERTO_PROCESOS, usuario admin)"
