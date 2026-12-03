# Asignaciones por incidente y unidades disponibles

Implementación local en feature/asignaciones-incidente desde origin/develop
(d327b76). Sin commits, push, PR ni despliegue. La selección múltiple usa
peticiones individuales. No se modificaron tablas, triggers ni datos existentes.

## Contrato de unidades para coordinar con Santiago

No hay un contrato previo de Santiago confirmado. Esta es la propuesta
implementada y verificada contra las tablas/vista existentes; falta su revisión
y la persistencia/administración de unidades bajo su responsabilidad.

GET /api/unidades/disponibles, Bearer OPERADOR o ADMINISTRADOR activo.
Sin cuerpo. Respuesta 200, array de unidades operativas sin asignación activa,
ordenado por ID. Vacío válido: []. Mantiene los campos del record Unidad actual:

```json
[
  {
    "id": 11,
    "nombre": "Ambulancia 01",
    "estado": "OPERATIVA",
    "latitud": null,
    "longitud": null,
    "servicioApoyoId": 2
  }
]
```

IDs y nombres del ejemplo son ilustrativos. Coordenadas son números o null;
servicioApoyoId es el ID real de PostgreSQL. No se añade código ni tipo de unidad
a este DTO para conservar la estructura existente. Fuente:
public.unidades_disponibles, estado OPERATIVA y ausencia de ASIGNADA/EN_ATENCION.
No existe un estado operativo DISPONIBLE ni EN_SERVICIO en este contrato.

La consulta es una fotografía, no una reserva. Revalidar siempre al asignar.
GET /api/unidades y POST /api/unidades no se cambian en esta tarea y todavía
usan el servicio anterior en memoria: no usar sus IDs como IDs persistentes.
Santiago debe coordinar su migración para que todo el catálogo sea coherente.
La inspección de Neon del 2 de diciembre encontró cero unidades y cero
asignaciones; esta tarea no carga unidades reales. GET disponibles devolverá []
hasta que exista carga válida en PostgreSQL. Las fixtures de prueba se revierten.

Texto para compartir con Santiago: implementar administración de unidades con
IDs BIGINT reales, estado OPERATIVA/FUERA_DE_SERVICIO y FK servicio_apoyo_id;
conservar GET /api/unidades/disponibles con {id,nombre,estado,latitud,longitud,
servicioApoyoId}. La API de asignaciones revalida y bloquea la fila de unidad.
No codificar IDs ni estados a partir de las listas anteriores en memoria.

## Consultar asignaciones de un incidente

GET /api/asignaciones?incidenteId=4, Authorization: Bearer <JWT>.
Sin cuerpo. Respuesta 200, array, orden fechaHoraAsignacion e ID. Incluye estados
activos y cerrados para conservar historial. Un incidente existente sin
asignaciones devuelve []. Incidente inexistente: 404.

```json
[
  {
    "id": 25,
    "incidenteId": 4,
    "unidadId": 11,
    "fechaHoraAsignacion": "2026-12-02T18:01:00Z",
    "estado": "ASIGNADA",
    "operadorId": 8,
    "motivoCancelacion": null
  }
]
```

Se conservan GET /api/asignaciones (sin filtro) y GET /api/asignaciones/{id}.
Operador/administrador consultan cualquier incidente/asignación. Ciudadano
consulta solo las de sus propios incidentes; intentar filtro/detalle ajeno: 403.
Sin filtro, el ciudadano recibe solo asignaciones de sus propios reportes;
operador/administrador reciben todas. No es necesario que un operador sea el
creador de la asignación para consultarla. Todas estas lecturas revalidan en
PostgreSQL cuenta activa y coincidencia de rol actual con el JWT.

## Crear una asignación

POST /api/asignaciones, solo OPERADOR activo. Headers:
Authorization: Bearer <JWT>, Content-Type: application/json.

```json
{"incidenteId":4,"unidadId":11}
```

IDs enteros positivos, ambos obligatorios. No recibir operadorId, fecha ni
estado como decisiones del cliente. Las propiedades antiguas/adicionales se
ignoran y no determinan los valores persistidos. Un array/lote no se admite.

Respuesta 201 Created con Location: /api/asignaciones/25 y el objeto individual
con la estructura anterior. PostgreSQL genera ID y CURRENT_TIMESTAMP, el
operador procede del JWT y cuenta actual, estado inicial siempre ASIGNADA,
motivoCancelacion null. ASIGNADA y EN_ATENCION ocupan la unidad.

Reglas acordadas:
- Prioridad BAJA/MEDIA/ALTA obligatoria antes de asignar; si falta, 409.
- Incidente PENDIENTE o EN_ATENCION; FINALIZADO/CANCELADO: 409.
- Varias unidades se representan mediante varias asignaciones independientes.
- La primera asignación pasa el incidente a EN_ATENCION por trigger existente,
  dentro de la misma transacción. Crear más no cierra ni finaliza el incidente.
- Solo OPERADOR crea; ADMINISTRADOR y CIUDADANO reciben 403.
- No se requiere que el operador ya tenga una asignación en el incidente.
- Una unidad solo puede tener una asignación activa en todo el sistema.
- Una asignación cerrada permanece como historial. No se incluyen en esta tarea
  endpoints para transiciones, cancelación o cierre.

## Selección múltiple y resultados parciales

Enviar una petición POST por unidad seleccionada, preferiblemente en secuencia.
No hay endpoint de lote ni transacción global para la selección. Si A devuelve
201 y B devuelve 409, A permanece creada; no compensar borrando ni cancelando.
Guardar por unidad el resultado, ID de asignación y message de error. Mostrar
resumen de éxitos/fallos, actualizar GET disponibles, asignaciones filtradas y
detalle del incidente (por el cambio a EN_ATENCION).

Ante 401 detener el envío y volver al login; ante 403 detener acciones prohibidas.
Ante conflicto de incidente cerrado o prioridad faltante, detener las restantes
y refrescar el detalle. Ante unidad ocupada/no operativa, informar de esa unidad
y decidir si continuar con las demás. No reenviar éxitos.

Un timeout o fallo de red no demuestra que el INSERT falló: consultar primero
las asignaciones del incidente y reconciliar por unidad activa. No hay clave de
idempotencia; el reintento de una unidad ya ocupada devuelve 409, incluso en el
mismo incidente. No prometer rollback de toda la selección.

## Transacciones y concurrencia

Orden: validar y bloquear cuenta/rol (FOR SHARE), bloquear incidente
(SELECT FOR UPDATE), comprobar estado/prioridad, bloquear unidad (FOR UPDATE),
revisar asignaciones activas y hacer INSERT parametrizado RETURNING.
El trigger SQL bloquea incidente y unidad en el mismo orden y cambia el estado
del incidente. El índice parcial uq_unidad_asignacion_activa protege la unicidad.
La segunda petición concurrente espera el bloqueo de unidad y revalida antes de
insertar. Una violación de ese índice se traduce a 409 sin exponer SQL.
No se reserva la disponibilidad al cargar el selector ni se usa memoria como
fuente de asignaciones. No se deshabilitaron restricciones ni triggers.

## Códigos y message

Todos los errores de API siguientes incluyen message. Se conservan los campos
fecha, estado, error, mensaje y ruta del manejador global.

| HTTP | Condición | message |
| --- | --- | --- |
| 400 | incidenteId ausente/null en POST | El ID del incidente es obligatorio |
| 400 | incidenteId cero/negativo | El ID del incidente debe ser positivo |
| 400 | unidadId ausente/null | El ID de la unidad es obligatorio |
| 400 | unidadId cero/negativo | El ID de la unidad debe ser positivo |
| 400 | ID de asignación cero/negativo | El ID de la asignación debe ser positivo |
| 400 | filtro/ID no numérico o fuera de rango | Uno de los parámetros tiene un formato inválido |
| 400 | JSON/cuerpo inválido, ausente o array | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta JWT Bearer | Falta el token en el header Authorization |
| 401 | JWT inválido/vencido | Token inválido o vencido |
| 403 | rol del token sin permiso para la operación | No tienes permiso para esta acción |
| 403 | cuenta eliminada/inactiva, rol cambiado o inactivo | La cuenta no está activa o su rol cambió |
| 403 | ciudadano solicita asignaciones ajenas | No tienes permiso para consultar las asignaciones de este incidente |
| 404 | incidente no encontrado | El incidente no existe |
| 404 | unidad no encontrada | La unidad no existe |
| 404 | asignación no encontrada | La asignación no existe |
| 409 | incidente cerrado | No se pueden asignar unidades a un incidente cerrado |
| 409 | prioridad faltante/inválida | El incidente debe tener prioridad antes de asignar unidades |
| 409 | unidad no operativa | La unidad está fuera de servicio |
| 409 | unidad activa, incluido conflicto del índice | La unidad ya tiene una asignación activa |
| 409 | otra restricción de integridad | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | fallo de base de datos | No se pudo completar la operación en la base de datos. Intenta de nuevo |

Ejemplo parcial de error: {"message":"La unidad ya tiene una asignación activa"}.
Si hay varios campos inválidos, se muestra el primero elegido por el validador.
Autenticación y rol del token preceden validación del cuerpo. Dentro del service:
cuenta actual, incidente existente, estado, prioridad, unidad existente,
estado operativo y ocupación. El frontend debe usar códigos y mostrar message.

## Pruebas y disponibilidad

./gradlew test bootJar: pruebas HTTP con repositorios simulados.
RV_DB_TESTS=true con TEST_CIUDADANO_EMAIL y TEST_OPERADOR_EMAIL existentes
activa pruebas PostgreSQL. AsignacionesPostgresTest usa fixtures transaccionales,
comprueba varias unidades, disponibilidad, rol/propiedad, requisitos y rechazo
por unicidad SQL, así como historial y liberación tras estados cerrados.
Confirma que las fixtures desaparecen después del rollback. Las secuencias
pueden avanzar. No hay una prueba simultánea de dos conexiones ni un reinicio
real del servidor; no se debe presentar como tales.

Para probar manualmente: reiniciar backend local desde esta rama, con la base
correcta y unidades reales cargadas/coordinadas con Santiago. No usar IDs de
las colecciones antiguas. Los cambios no están en Render ni publicados en Git.
