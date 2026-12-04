# Edición ciudadana de incidentes

Rama local `feature/edicion-incidente`, desde `origin/develop` `f4d316e`.
Regla aprobada: solo el ciudadano dueño, con cuenta y rol actuales activos,
puede editar su reporte mientras permanezca PENDIENTE.

## Contrato para Front

`PUT /api/incidentes/{id}`

`Authorization: Bearer <JWT de CIUDADANO>`

`Content-Type: application/json`

```json
{
  "descripcion": "Obstáculo en el carril derecho",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "tipoIncidenteId": 5
}
```

Es un reemplazo completo de esos cuatro campos, no un PATCH. Todos son
obligatorios, igual que en creación. La descripción no puede estar vacía ni
contener solo espacios y se guarda con strip(). Latitud debe estar entre -90 y
90; longitud entre -180 y 180, ambos límites incluidos. tipoIncidenteId debe ser
entero positivo y corresponder a un tipo activo existente en PostgreSQL.
Las coordenadas se guardan en NUMERIC(9,6), como en creación; la respuesta
contiene la precisión persistida de hasta seis decimales.

El DTO solo contiene estos campos. Como los DTO actuales, ignora campos extra;
enviar prioridad, estado, usuarioId, id, fechaHoraReporte o motivoCancelacion no
modifica sus valores. No se toma el propietario ni el rol desde el cuerpo.
OPERADOR y ADMINISTRADOR no editan estos datos, aunque el reporte esté pendiente.
No se exige prioridad null: una prioridad ya asignada se conserva.

Respuesta `200 OK`, objeto Incidente completo con la forma actual de GET por ID:

```json
{
  "id": 4,
  "descripcion": "Obstáculo en el carril derecho",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "prioridad": "MEDIA",
  "estado": "PENDIENTE",
  "usuarioId": 7,
  "tipoIncidenteId": 5,
  "fechaHoraReporte": "2026-12-03T16:00:00Z",
  "motivoCancelacion": null
}
```

Ejemplo ilustrativo; no son IDs de una prueba autorizada en producción. Conserva
ID, prioridad, estado, usuario, fecha, motivo e historial de asignaciones.
Solo actualiza descripción, coordenadas y tipo mediante UPDATE parametrizado.

## Tipos activos y solicitudes idénticas

`GET /api/tipos-incidente` sigue devolviendo únicamente tipos activos de
PostgreSQL. Si el tipo actual se desactivó, el detalle conserva su ID histórico,
pero al guardar es obligatorio elegir un tipo activo, incluso si no se cambió
ese ID en el formulario. No se reactiva ni sustituye automáticamente un tipo.
No se devuelve 404 para tipos inexistentes: como en creación, es 400 con el
mensaje de la tabla siguiente.

Una solicitud idéntica devuelve 200 si cuenta, propiedad, estado y tipo siguen
siendo válidos. No cambia fecha ni prioridad. No hay una excepción que permita
un guardado idéntico después de pasar a EN_ATENCION o cerrar: responde 409.

## Errores exactos

Los errores de API son JSON con `message`; conservan además los campos existentes
fecha, estado, error, mensaje y ruta. No se cambian contratos anteriores.

| HTTP | Condición | message |
| --- | --- | --- |
| 400 | descripción ausente, null, vacía o solo espacios | La descripción es obligatoria |
| 400 | latitud ausente/null | La latitud es obligatoria |
| 400 | latitud fuera de rango | La latitud debe estar entre -90 y 90 |
| 400 | longitud ausente/null | La longitud es obligatoria |
| 400 | longitud fuera de rango | La longitud debe estar entre -180 y 180 |
| 400 | tipoIncidenteId ausente/null | El tipo de incidente es obligatorio |
| 400 | tipoIncidenteId cero/negativo | El ID del tipo debe ser positivo |
| 400 | tipo inexistente o inactivo, incluso el tipo actual | El tipo de incidente no existe o está inactivo |
| 400 | ID de ruta cero/negativo | El ID del incidente debe ser positivo |
| 400 | ID de ruta no numérico/fuera de rango | Uno de los parámetros tiene un formato inválido |
| 400 | cuerpo ausente, JSON/formato de campo inválido | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta Bearer | Falta el token en el header Authorization |
| 401 | token inválido/vencido | Token inválido o vencido |
| 403 | rol del token sin permiso | No tienes permiso para esta acción |
| 403 | ciudadano/rol actual inactivo, eliminado o cambiado | La cuenta no está activa o su rol cambió |
| 403 | reporte de otro ciudadano | No tienes permiso para editar este incidente |
| 404 | reporte inexistente | El incidente no existe |
| 409 | EN_ATENCION, FINALIZADO o CANCELADO | Solo se pueden editar incidentes PENDIENTE |
| 409 | restricción SQL de integridad | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | fallo de acceso/bloqueo de base | No se pudo completar la operación en la base de datos. Intenta de nuevo |

Precedencia: JWT y rol del token, DTO, cuenta/rol actuales, ID, existencia,
propiedad, estado, tipo activo, escritura. El manejador devuelve el primer error
de validación: si faltan varios campos no debe dependerse de su orden entre sí.

## Concurrencia

La transacción bloquea cuenta/rol FOR SHARE, incidente FOR UPDATE y tipo activo
FOR SHARE. Propiedad y estado se verifican después de bloquear el incidente,
usando la versión actual de PostgreSQL. El tipo no puede desactivarse ni borrarse
entre su validación y el commit de edición. Una desactivación posterior sí puede
dejar un tipo histórico inactivo, igual que en reportes existentes.

Se comparte bloqueo de incidente con asignaciones, prioridad y cierre manual:

- Edición y asignación: si edición gana, ambas pueden funcionar (200/201) y la
  asignación ve el reporte editado. Si asignación gana, edición devuelve 409 al
  ver EN_ATENCION. No se devuelve a PENDIENTE ni se borra la asignación.
- Edición e inicio de atención de una asignación: el incidente ya está EN_ATENCION
  desde la creación de la asignación, así que la edición devuelve 409.
- Edición y prioridad: ambas pueden devolver 200. Solo escriben sus propias
  columnas; la prioridad final se conserva aunque la edición termine después.
- Edición y cancelación del incidente: si edita primero, ambas pueden devolver
  200; si cierra primero, edición devuelve 409. No hay reapertura. Finalización
  manual requiere una FINALIZADA; el incidente normal ya no está PENDIENTE.
- Dos ediciones: si ambas siguen autorizadas y PENDIENTE, ambas devuelven 200.
  Se serializan y la última que obtiene el bloqueo reemplaza los cuatro campos
  editables completos. No se mezclan campos de formularios distintos. No hay
  versión, ETag, If-Match ni detección de formularios obsoletos; no se promete 409
  por dos pestañas editando. Ninguna sobrescribe datos operativos.

Frontend debe enviar exactamente los cuatro campos, reutilizar el formulario
con `?id=ID` sin alterar creación, mostrar controles solo al dueño PENDIENTE,
bloquear doble envío y consultar detalle tras 200/409. Ante error de red,
reconsultar antes de reintentar: una repetición podría sobrescribir una edición
más reciente. Mostrar message para errores y actualizar el catálogo si un tipo
se desactivó. CORS mantiene los orígenes actuales y admite PUT, Authorization y
Content-Type.

## Pruebas y disponibilidad

Pruebas HTTP con MockMvc y PostgreSQL local aislado, sin abrir servidor HTTP ni
usar el puerto 8080. La URL de las pruebas SQL es fija a
`jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test`; deshabilitan importación
de .env, comprueban nombre de base/dirección y usan solo datos ficticios locales.

```powershell
.\scripts\probar-estados-local.ps1 -PostgresBin '../tmp/postgres-estados/pgsql/bin'
```

El script habilita RV_LOCAL_DB_TESTS y deshabilita RV_DB_TESTS (pruebas remotas),
ejecuta test y bootJar y detiene el PostgreSQL local si lo inició.

Verificado el 3 de diciembre de 2026: BUILD SUCCESSFUL, 145 pruebas totales,
138 aprobadas, 7 remotas omitidas y cero fallos. Nuevas: 17 pruebas HTTP en
EdicionIncidenteTest y 13 pruebas SQL en EdicionIncidenteLocalPostgresTest.
Incluyen campos extra, identidad/prioridad/fecha, límites y precisión,
peticiones idénticas, tipo inactivo/inexistente, propiedad, JWT, cuenta/rol
actuales, estados no editables, historial intacto y las cinco carreras descritas.
Las carreras usan conexiones/transacciones independientes; no son simulaciones
de repositorio. El script cerró el PostgreSQL local que inició. Informe:
build/reports/tests/test/index.html. No hay servidor HTTP manual levantado por
esta tarea; las verificaciones HTTP se ejecutaron con MockMvc.

Solo local: pendiente de commits, push, PR, merges y despliegue por autorización
del usuario. No se toca Neon/producción, no se aplican migraciones ni se cambian
triggers. No se publica ni modifica frontend desde esta tarea. No conectar
la escritura a Render hasta integrar y comprobar el despliegue autorizado.
