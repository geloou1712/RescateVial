# Cierre manual de incidentes

Rama local `feature/cierre-incidente`, basada en `origin/develop` `afec079`.
Implementación local; no se publica con esta tarea. No requiere migraciones SQL.

## Contrato

`PUT /api/incidentes/{id}/estado`, con `Authorization: Bearer <JWT de OPERADOR>`
y `Content-Type: application/json`. Solo una cuenta y rol OPERADOR actualmente
ACTIVOS en PostgreSQL pueden cerrar; no se exige ser creador de las asignaciones.
CIUDADANO y ADMINISTRADOR reciben 403.

Finalizar:

```json
{"estado":"FINALIZADO"}
```

Cancelar:

```json
{"estado":"CANCELADO","motivoCancelacion":"El ciudadano ya no requiere apoyo"}
```

El estado es obligatorio y estricto: solo FINALIZADO o CANCELADO, sin espacios
ni minúsculas. El motivo al cancelar es obligatorio, no vacío ni solo espacios,
y se guarda sin espacios exteriores. Al finalizar debe omitirse o ser null;
incluso una cadena vacía se rechaza. El ID es un entero positivo de 64 bits.
Los campos adicionales se ignoran y no permiten modificar la identidad,
descripción, coordenadas, prioridad, usuario, tipo ni fecha del reporte.

Respuesta: `200 OK`, objeto Incidente completo, misma forma de GET por ID.
Ejemplo ilustrativo de cancelación:

```json
{
  "id": 4,
  "descripcion": "Obstáculo en la vía",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "prioridad": "MEDIA",
  "estado": "CANCELADO",
  "usuarioId": 7,
  "tipoIncidenteId": 5,
  "fechaHoraReporte": "2026-12-03T16:00:00Z",
  "motivoCancelacion": "El ciudadano ya no requiere apoyo"
}
```

Al finalizar devuelve FINALIZADO y motivoCancelacion null. No se inventan fecha
de cierre ni operador de cierre: el modelo y esquema actuales no los tienen.

## Reglas del esquema existente

Se aceptan únicamente incidentes abiertos (PENDIENTE o EN_ATENCION).
Para cualquiera de los destinos no debe existir ninguna asignación ASIGNADA o
EN_ATENCION. Para FINALIZADO debe existir al menos una FINALIZADA. Para CANCELADO
se exige motivo y no se exige prioridad ni asignaciones previas. Las asignaciones
CANCELADA/FINALIZADA permanecen intactas. No se cancelan asignaciones en cascada,
no se cambian unidades y no se cierra automáticamente al terminar su atención.

| Origen | FINALIZADO | CANCELADO |
| --- | --- | --- |
| PENDIENTE | Solo si tiene una FINALIZADA y ninguna activa (*) | Sí, sin activas y con motivo |
| EN_ATENCION | Sí, con al menos una FINALIZADA y ninguna activa | Sí, sin activas y con motivo |
| FINALIZADO / CANCELADO | 409 | 409 |

(*) El trigger SQL no exige explícitamente EN_ATENCION para finalizar. Se conserva
esa regla sin endurecerla: en el flujo normal PENDIENTE no tiene atenciones
finalizadas y responde 409; la primera asignación lo pasa a EN_ATENCION y no
puede volver a PENDIENTE. Cancelar después de una atención finalizada está
permitido si no quedan activas. No se permiten reapertura ni repeticiones de
cierre, ni cambiar un motivo de un incidente cerrado.

## Errores exactos

Todos incluyen `message` y los campos existentes fecha, estado, error, mensaje,
ruta. Si fallan varias reglas se devuelve la primera, en este orden: JWT/rol
del token, cuerpo DTO, cuenta/rol actual, ID, motivo, existencia, cerrado,
asignaciones activas, atención finalizada.

| HTTP | Condición | message |
| --- | --- | --- |
| 400 | estado ausente, null o destino inválido | El estado debe ser FINALIZADO o CANCELADO |
| 400 | cancelar sin motivo válido | El motivo de cancelación es obligatorio |
| 400 | motivo no null al finalizar | El motivo de cancelación solo se permite al cancelar |
| 400 | ID cero o negativo | El ID del incidente debe ser positivo |
| 400 | ID no numérico o fuera de rango | Uno de los parámetros tiene un formato inválido |
| 400 | JSON/cuerpo ausente o inválido | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta Bearer | Falta el token en el header Authorization |
| 401 | token inválido o vencido | Token inválido o vencido |
| 403 | rol del token sin permiso | No tienes permiso para esta acción |
| 403 | cuenta/rol actual inactivo, eliminado o cambiado | La cuenta no está activa o su rol cambió |
| 404 | incidente inexistente | El incidente no existe |
| 409 | cerrado, incluso repetición del mismo destino | El incidente ya está cerrado |
| 409 | tiene ASIGNADA/EN_ATENCION | Hay asignaciones activas; no se puede cerrar el incidente |
| 409 | finalizar sin FINALIZADA | Debe existir al menos una atención finalizada |
| 409 | restricción SQL de integridad | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | fallo de acceso/bloqueo de base | No se pudo completar la operación en la base de datos. Intenta de nuevo |

## Transacción y frontend

Se bloquea la cuenta/rol con FOR SHARE y luego el incidente con FOR UPDATE.
La creación y los cambios de estado de asignaciones comparten ese bloqueo.
Se verifican las asignaciones después de adquirirlo y se actualizan solamente
estado y motivo_cancelacion mediante SQL parametrizado con RETURNING. Los
triggers existentes siguen siendo la defensa SQL; no se modifica el esquema.

Dos cierres concurrentes producen un 200 y un 409. Ante creación concurrente,
o gana la asignación y el cierre devuelve 409, o gana el cierre y se rechaza la
creación; nunca queda un incidente cerrado con asignaciones activas.
Ante finalización concurrente de la última atención, el cierre puede responder
409 si llegó antes, o 200 si ve la finalización ya confirmada. Reconsultar antes
de reintentar tras un fallo de red; no hay clave de idempotencia.

Frontend debe mantener los controles de cierre separados de los de asignación,
deshabilitar envíos duplicados y, tras 200/409, refrescar detalle, asignaciones y
listado de incidentes. Mostrar el message recibido en errores. Una selección de
botones válida en pantalla no sustituye la revalidación de la API. CORS conserva
los orígenes configurados y permite PUT, Authorization y Content-Type.

## Verificación y disponibilidad

Pruebas HTTP sin base remota y pruebas transaccionales con PostgreSQL local
aislado. Se ejecutan con `scripts/probar-estados-local.ps1`, que habilita
RV_LOCAL_DB_TESTS=true y deshabilita RV_DB_TESTS. La conexión de las pruebas SQL
es fija a 127.0.0.1:55439/rescatevial_estados_test, sin importar .env.

Ejecución comprobada el 3 de diciembre de 2026:

```powershell
.\scripts\probar-estados-local.ps1 -PostgresBin '../tmp/postgres-estados/pgsql/bin'
```

Resultado: BUILD SUCCESSFUL, test y bootJar; 115 pruebas totales, 108 aprobadas,
7 omitidas (clases remotas deshabilitadas), cero fallos. De las nuevas pruebas,
13 son HTTP (CierreIncidenteTest) y 10 usan PostgreSQL real local
(CierreIncidenteLocalPostgresTest). Se comprobaron motivos/destinos inválidos,
JWT, roles, cuenta desactivada, cambio de rol y rol inactivo, historial y datos
originales, ambas clases de asignaciones activas, falta de finalizadas y cierre
con historial mixto. Las carreras usan conexiones y transacciones independientes:
dos cierres, cierre contra asignación nueva y cierre contra última finalización.
La suite anterior también pasó. El script detuvo el servidor local que inició.

Informe local de Gradle: build/reports/tests/test/index.html. Las pruebas HTTP
son solicitudes guardadas con aserciones, repetibles con el mismo comando.

No se realizan commits, push, PR, merges ni despliegues. Neon y Render permanecen
sin cambios y no se utilizan registros de producción para probar. Antes de
conectar estos controles en producción se debe integrar a develop/main,
desplegar main autorizado y verificar la API pública.
