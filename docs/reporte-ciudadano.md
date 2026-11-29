# Reporte ciudadano: contrato de API

Implementación local en `feature/reporte-ciudadano`, basada en `origin/develop`.
No publicada ni desplegada. Este cambio conserva las rutas existentes.

## Crear

`POST /api/incidentes`, `Authorization: Bearer <JWT de CIUDADANO>`,
`Content-Type: application/json`.

```json
{
  "descripcion": "Obstáculo en la vía",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "tipoIncidenteId": 1
}
```

El ID del ejemplo es ilustrativo: debe existir y estar activo en PostgreSQL.
Descripción obligatoria y no vacía, coordenadas numéricas en [-90,90] y
[-180,180], tipo entero positivo. La descripción se guarda sin espacios exteriores.
Los campos antiguos usuarioId, prioridad y estado no forman parte del DTO:
si se envían, no determinan los valores guardados. Tampoco se acepta una fecha
aportada por el cliente como fecha del reporte.

El interceptor verifica JWT y rol; el service comprueba además que la cuenta y
su rol CIUDADANO sigan activos en la base. La transacción verifica el tipo activo
y bloquea las filas de referencia mientras hace el INSERT parametrizado.
PostgreSQL genera ID y fecha; el servidor fija estado PENDIENTE y prioridad NULL.
INSERT RETURNING devuelve la fila realmente almacenada, incluidas coordenadas
redondeadas a la precisión NUMERIC(9,6) de las columnas.

Respuesta `201 Created`, header `Location: /api/incidentes/25`.
Ejemplo con la estructura comprobada; ID, usuario, tipo y fecha son ilustrativos:

```json
{
  "id": 25,
  "descripcion": "Obstáculo en la vía",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "prioridad": null,
  "estado": "PENDIENTE",
  "usuarioId": 7,
  "tipoIncidenteId": 1,
  "fechaHoraReporte": "2026-11-28T18:00:00Z",
  "motivoCancelacion": null
}
```

Errores contienen `message`; se conservan además los campos del manejador global
`fecha`, `estado`, `error`, `mensaje` y `ruta`.
Ejemplo parcial: `{"message":"El tipo de incidente no existe o está inactivo"}`.

- 400: campos inválidos, JSON inválido o tipo inexistente/inactivo.
- 401: token faltante, inválido o vencido.
- 403: rol insuficiente o cuenta ciudadana que ya no está activa.
- 409: conflicto de integridad de la base.
- 503: fallo de acceso a la base, sin detalles SQL ni credenciales.

## Consulta del reporte guardado

`GET /api/incidentes`: el ciudadano obtiene solo sus reportes; operador y
administrador obtienen la lista. `GET /api/incidentes/{id}` devuelve el detalle,
404 si no existe y 403 si el ciudadano intenta acceder al reporte ajeno.
`GET /api/incidentes/pendientes` admite operador/administrador. La cola se
reconstruye desde PostgreSQL en orden fecha/ID en cada consulta, también tras reiniciar.
Estas consultas reemplazan las colecciones y datos de ejemplo en memoria.

## Disponibilidad y dependencias

Local: con esta rama, `.env` válido y `./gradlew bootRun` (o `gradlew.bat bootRun`
en Windows). Requiere las tablas ya creadas por la adaptación SQL; no ejecutar
el SQL inicial ni recrear la base.

Catálogo integrado el 28 de noviembre: GET /api/tipos-incidente consulta
PostgreSQL y solo devuelve tipos activos, conservando id, nombre y descripcion.
GET /api/tipos-incidente/{id} devuelve 404 con message si no existe o está inactivo.
POST /api/tipos-incidente ahora persiste en PostgreSQL y exige ADMINISTRADOR.

Se aplicó sql/004_catalogo_tipos_incidente.sql sobre la tabla vacía existente:
3 = Choque, 4 = Avería, 5 = Obstáculo. El script solo inserta nombres inexistentes,
no fija IDs ni modifica/reactiva registros. Estos IDs corresponden a esta base;
el formulario siempre debe obtenerlos desde GET, sin codificarlos como constantes.
No se recreó el esquema. La prueba transaccional confirma catálogo activo, detalle,
rechazo del tipo inactivo y uso del ID devuelto en el POST de reporte.

API local iniciada en http://localhost:8080 para la prueba del frontend,
con orígenes CORS http://localhost:5173 y http://127.0.0.1:5173.
Usar VITE_API_URL=http://localhost:8080 en el entorno local de Vite y reiniciarlo.
Login y catálogo comprobados por HTTP local; creación correcta comprobada con
MockMvc y PostgreSQL en una transacción revertida. No se dejó un reporte de prueba
permanente. La carga inicial de los tres tipos sí permanece en Neon.

Render: todavía sirve la implementación anterior; este cambio local no ha sido
commiteado, publicado ni desplegado. Tras la revisión, el usuario decidirá los
commits, PR e integración. Solo anunciar disponibilidad pública tras desplegar
el commit elegido y verificar el POST público; no hay una hora prometida.

## Verificación

Suite local: `./gradlew test bootJar`. ReporteCiudadanoTest cubre contrato HTTP,
validación, identidad no suplantable, roles, propiedad y errores JSON.

Prueba optativa PostgreSQL: establecer `RV_DB_TESTS=true` y
`TEST_CIUDADANO_EMAIL` con el correo de una cuenta ciudadana existente; ejecutar
`./gradlew test --tests '*ReportePostgresTest'`. Usa la conexión de `.env` y
`spring.sql.init.mode=never`. Inserta un tipo temporal y un reporte dentro de
una transacción con rollback. Comprueba 201, Location, fila SQL y detalle HTTP,
y luego comprueba que ambas filas ya no existen. Las secuencias pueden avanzar.
No demuestra un reinicio real del proceso ni una petición de red contra Render.
