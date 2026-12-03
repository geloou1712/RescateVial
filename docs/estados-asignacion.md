# Atención, finalización y cancelación de asignaciones

Rama local: feature/estados-asignacion desde origin/develop dba890c.
Sin commits, push, PR ni despliegues realizados en esta tarea.

## Contrato para frontend

PUT /api/asignaciones/{id}/estado
Authorization: Bearer <JWT de OPERADOR>
Content-Type: application/json

Iniciar atención:

```json
{"estado":"EN_ATENCION"}
```

Finalizar:

```json
{"estado":"FINALIZADA"}
```

Cancelar:

```json
{"estado":"CANCELADA","motivoCancelacion":"La unidad debe atender otra emergencia"}
```

Estado es obligatorio y acepta únicamente esas cadenas exactas en mayúsculas.
El ID de asignación es entero positivo. No se admite lote. motivoCancelacion
es obligatorio y no vacío al cancelar; se guarda sin espacios exteriores.
Para los otros estados debe omitirse o ser null; incluso una cadena vacía
como motivo se rechaza si no se está cancelando. Campos adicionales se ignoran
según el comportamiento existente: no pueden cambiar identidad, unidad,
incidente, operador creador ni fechaHoraAsignacion.

Respuesta: 200 OK, application/json, objeto Asignacion completo con la misma
estructura que GET /api/asignaciones/{id}. Ejemplo ilustrativo de cancelación:

```json
{
  "id": 25,
  "incidenteId": 4,
  "unidadId": 11,
  "fechaHoraAsignacion": "2026-12-02T18:01:00Z",
  "estado": "CANCELADA",
  "operadorId": 8,
  "motivoCancelacion": "La unidad debe atender otra emergencia"
}
```

Las otras acciones devuelven EN_ATENCION o FINALIZADA y motivoCancelacion null.
La fecha y operadorId siguen siendo los de la creación de la asignación.
Cualquier operador actualmente activo puede ejecutar la operación; no se exige
ser su creador. ADMINISTRADOR y CIUDADANO no pueden cambiar estados.

## Matriz de transiciones

| Estado actual | Destinos permitidos |
| --- | --- |
| ASIGNADA | EN_ATENCION, CANCELADA |
| EN_ATENCION | FINALIZADA, CANCELADA |
| FINALIZADA | Ninguno |
| CANCELADA | Ninguno |

No se permite finalizar directamente desde ASIGNADA, regresar a ASIGNADA,
reabrir una cerrada ni repetir el estado actual. Una repetición responde 409;
si se pierde la respuesta por red, volver a consultar el detalle antes de
reintentar. ASIGNADA en el cuerpo es 400 porque no es un destino válido.

Se comprueba JWT, rol del token y cuenta/rol actuales en PostgreSQL. Un JWT no
vencido no autoriza a una cuenta desactivada o cuyo rol ya cambió.

## Historial, disponibilidad e incidente

El UPDATE solo cambia estado y motivoCancelacion. Se conserva la fila y toda
su identidad. Al finalizar/cancelar deja de contar como asignación activa y la
vista unidades_disponibles vuelve a incluir su unidad si sigue OPERATIVA y no
existe otra asignación activa. No se escribe un segundo estado DISPONIBLE ni
se vuelve operativa una unidad FUERA_DE_SERVICIO.

Iniciar atención no vuelve a cambiar el estado del incidente: el trigger de
creación ya lo dejó EN_ATENCION al asignar la primera unidad. Finalizar o
cancelar asignaciones tampoco finaliza/cancela el incidente ni lo regresa a
PENDIENTE. Incluso con cero activas, el cierre del incidente es una acción manual
independiente. Esta tarea no agrega un endpoint de cierre del incidente.

Tras 200, reemplazar la asignación en pantalla y refrescar asignaciones,
unidades disponibles y detalle del incidente. Ante 409, mostrar message y
refrescar para ver el estado que ganó. Bloquear botones mientras se envía.
La API sigue validando aunque la interfaz o una pestaña estén desactualizadas.
CORS ya admite PUT, Authorization y Content-Type para los orígenes configurados.

## Códigos y message exactos

Todos los errores de API de esta tabla son JSON e incluyen message; se
conservan además fecha, estado, error, mensaje y ruta del manejador global.

| HTTP | Condición | message |
| --- | --- | --- |
| 400 | estado ausente, null o fuera del contrato | El estado debe ser EN_ATENCION, FINALIZADA o CANCELADA |
| 400 | cancelar sin motivo o solo espacios | El motivo de cancelación es obligatorio |
| 400 | motivo no null al iniciar/finalizar | El motivo de cancelación solo se permite al cancelar |
| 400 | ID cero/negativo | El ID de la asignación debe ser positivo |
| 400 | ID no numérico/fuera de rango | Uno de los parámetros tiene un formato inválido |
| 400 | cuerpo/JSON inválido o ausente | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta Bearer | Falta el token en el header Authorization |
| 401 | token inválido/vencido | Token inválido o vencido |
| 403 | rol del token sin permiso | No tienes permiso para esta acción |
| 403 | cuenta/rol actual inactivo, eliminado o cambiado | La cuenta no está activa o su rol cambió |
| 404 | asignación inexistente | La asignación no existe |
| 404 | referencia a incidente inexistente (defensa) | El incidente no existe |
| 404 | referencia a unidad inexistente (defensa) | La unidad no existe |
| 409 | incidente ya cerrado | No se puede cambiar una asignación de un incidente cerrado |
| 409 | asignación FINALIZADA/CANCELADA | La asignación ya está cerrada |
| 409 | salto no permitido o repetición de estado activo | Transición de asignación no permitida |
| 409 | conflicto de integridad de PostgreSQL | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | fallo de acceso/bloqueo de base | No se pudo completar la operación en la base de datos. Intenta de nuevo |

Ejemplo parcial: {"message":"La asignación ya está cerrada"}.
Autenticación y rol del token se validan antes del cuerpo; luego cuenta actual,
ID, motivo, existencia, bloqueos, incidente cerrado, asignación cerrada y
transición. Si varias condiciones fallan, mostrar el primer error recibido.

## Transacciones y concurrencia

Se valida/bloquea cuenta y rol con FOR SHARE. Se lee la identidad inmutable de
la asignación para conocer sus referencias. Se bloquean incidente, unidad y
asignación, en ese orden, con FOR UPDATE, compatible con la creación. Después
se relee el estado actual y se valida la transición. Se actualiza mediante SQL
parametrizado y RETURNING; los triggers existentes siguen protegiendo el
historial y las transiciones. El bloqueo de incidente también coordina el cierre.

No se decide a partir de la primera lectura del estado: puede quedar obsoleta
mientras se espera. Dos cierres de la misma asignación se serializan: uno
responde 200 y el otro 409. Dos inicios iguales también dan 200/409. Un inicio
seguido de cancelación puede producir dos 200 si ambos cambios son legales,
o 409 al inicio si ganó antes la cancelación. El resultado conserva el historial.
La creación concurrente en otra incidencia comparte bloqueo de unidad e índice
parcial y no puede dejar dos activas. Los fallos de red no implican rollback:
consultar antes de reintentar. No hay clave de idempotencia.

## Qué se probó y cómo repetirlo

Pruebas HTTP: EstadoAsignacionTest con MockMvc, sin base de producción.
Pruebas SQL y carreras reales: EstadoAsignacionLocalPostgresTest, con PostgreSQL
local y conexiones/transacciones independientes de dos hilos. Incluye:

- Todas las transiciones legales; salto prohibido y motivos obligatorios.
- Permisos y cambio real de rol/cuenta en la base local.
- Historial, operador/fecha originales y liberación de unidad operativa.
- Unidad fuera de servicio no se vuelve disponible al cancelar.
- Finalización contra cancelación; dos inicios concurrentes.
- Dos incidentes compitiendo por la misma unidad.
- Cancelación contra reasignación de unidad.
- Cierre manual SQL contra finalización de asignación.

La base de prueba es exclusivamente
jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test, usuario rv_test,
sin contraseña porque el cluster de pruebas usa trust solo en loopback.
La clase desactiva spring.config.import, no lee .env y verifica nombre de base
más dirección del servidor. Se habilita solo con RV_LOCAL_DB_TESTS=true.
Las pruebas que usan Neon permanecen deshabilitadas (RV_DB_TESTS=false).
Los registros ficticios se guardan solo en esta base local aislada para permitir
commits reales entre conexiones, nunca en Neon. Los datos quedan en tmp y
pueden reutilizarse en ejecuciones posteriores con identificadores únicos.

En Windows, con binarios PostgreSQL previamente obtenidos de fuente oficial:

```powershell
.\scripts\probar-estados-local.ps1 -PostgresBin '<ruta-a-pgsql>\bin'
```

El script inicia/reutiliza un cluster de tmp, enlazado solo a 127.0.0.1:55439,
crea únicamente la base de prueba si falta y aplica sql/001 y sql/002 solo si
sus tablas de prueba aún no existen. Ejecuta test bootJar, restaura las variables
y detiene el servidor si lo inició. No descarga binarios ni instala servicios.
El 3 de diciembre se usó PostgreSQL 17.12 de EDB, con SHA256 verificado:
520c8c6f19abb3b31fa83ec5e486e2f769eedd7593d94e60a7cda8a5bfb4df91.
Fuentes: https://www.postgresql.org/download/windows/ y
https://www.enterprisedb.com/download-postgresql-binaries.

sql/002_operacion_rescatevial.sql se incorporó al repositorio como copia del
esquema operativo ya preparado en output/sql. No es una migración incremental
para Neon ni se debe ejecutar sobre la base existente. La aplicación mantiene
spring.sql.init.mode=never. Ningún esquema/trigger de producción fue cambiado.

## Local frente a publicado

Al iniciar: origin/develop dba890c y origin/main d6cfd3c ya incluían creación y
consulta de asignaciones, pero no PUT /api/asignaciones/{id}/estado.
Este endpoint, DTO, validaciones y pruebas están solo en la rama local.
No se verificó ni cambió el commit activo en Render durante esta tarea.
No hubo commits, push, PR ni despliegues, ni consultas/escrituras a la base de
producción para las pruebas. Para probar el formulario manualmente contra la
base aislada, arrancar el backend con spring.config.import vacío, URL/usuario
locales, JWT_SECRET ficticio y origen local configurados explícitamente; no usar
.env de Neon. No conectar la interfaz publicada a esta operación hasta integrar,
desplegar y comprobar la versión autorizada.
