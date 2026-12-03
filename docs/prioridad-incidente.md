# Actualizar prioridad de un incidente

Implementado localmente en feature/prioridad-incidente, desde origin/develop
(c6ef985). Sin commits, push, PR ni despliegue. Render todavía no ofrece esta
operación. El PDF de pendientes es contexto; las decisiones de esta operación
se acordaron con el usuario el 2 de diciembre de 2026.

## Contrato para feature/detalle-operador

Método: PUT. Ruta: /api/incidentes/{id}/prioridad.
Headers: Authorization: Bearer <JWT>, Content-Type: application/json.
El ID es entero positivo de 64 bits. No se modifican rutas existentes.

```json
{"prioridad":"ALTA"}
```

Único campo de entrada: prioridad, obligatorio, cadena exacta BAJA, MEDIA o ALTA.
No acepta null, vacío, espacios exteriores ni minúsculas. No se recibe operadorId.
Los campos JSON adicionales se ignoran según el comportamiento del proyecto;
no modifican estado, ciudadano, descripción, coordenadas ni fecha.

Respuesta: 200 OK, application/json, incidente completo con la misma estructura
del detalle. Ejemplo ilustrativo, con IDs y fecha de ejemplo:

```json
{
  "id": 25,
  "descripcion": "Obstáculo en la vía",
  "latitud": 19.4326,
  "longitud": -99.1332,
  "prioridad": "ALTA",
  "estado": "PENDIENTE",
  "usuarioId": 7,
  "tipoIncidenteId": 5,
  "fechaHoraReporte": "2026-11-28T18:00:00Z",
  "motivoCancelacion": null
}
```

## Reglas acordadas

- Solo OPERADOR. CIUDADANO y ADMINISTRADOR reciben 403.
- Además del JWT, comprueba que el usuario exista, siga ACTIVO y tenga el rol
  OPERADOR activo en PostgreSQL. Un JWT anterior no evita esta validación.
- Permite asignar/cambiar prioridad en PENDIENTE y EN_ATENCION.
- FINALIZADO y CANCELADO devuelven 409, aunque la prioridad solicitada sea igual.
- Repetir el mismo valor en un estado permitido devuelve 200 con el incidente.
- No cambia estado, propietario, fecha, motivos ni otros campos del incidente.
- No requiere que el operador tenga ya una asignación en ese incidente.
- Transacción: valida y bloquea usuario/rol con FOR SHARE, bloquea incidente con
  SELECT FOR UPDATE, valida su estado y ejecuta UPDATE parametrizado RETURNING.
  El cierre y otras actualizaciones de esa fila esperan el bloqueo; dos cambios
  de prioridad válidos se serializan y prevalece el último aplicado.
- La cola de pendientes se reconstruye desde PostgreSQL, por lo que muestra
  la prioridad guardada sin mantener una copia de incidentes en memoria.

## Errores: códigos y message exactos

Todos los siguientes errores son application/json con message. El manejador
conserva los campos adicionales fecha, estado, error, mensaje y ruta.

| HTTP | Condición | message |
| --- | --- | --- |
| 400 | prioridad ausente, null o valor fuera del contrato | La prioridad debe ser BAJA, MEDIA o ALTA |
| 400 | ID cero o negativo | El ID del incidente debe ser positivo |
| 400 | ID no numérico o fuera del rango long | Uno de los parámetros tiene un formato inválido |
| 400 | cuerpo ausente, JSON inválido o estructura no deserializable | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta Bearer | Falta el token en el header Authorization |
| 401 | token inválido o vencido | Token inválido o vencido |
| 403 | rol del token distinto de OPERADOR | No tienes permiso para esta acción |
| 403 | cuenta eliminada/inactiva, rol actual distinto o rol inactivo | Se requiere una cuenta operadora activa para modificar la prioridad |
| 404 | incidente inexistente | El incidente no existe |
| 409 | estado distinto de PENDIENTE o EN_ATENCION | La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION |
| 409 | restricción de integridad SQL | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | fallo de acceso a base de datos | No se pudo completar la operación en la base de datos. Intenta de nuevo |

Ejemplo de error completo (fecha e ID ilustrativos):

```json
{
  "fecha": "2026-12-02T06:00:00Z",
  "estado": 409,
  "error": "Conflict",
  "mensaje": "La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION",
  "ruta": "/api/incidentes/25/prioridad",
  "message": "La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION"
}
```

La autenticación y el rol del token se verifican antes de validar el cuerpo.
El cuerpo se valida antes de comprobar el rol actual en la base, ID positivo,
existencia y estado. Si hay varios errores, corregir el indicado y reintentar.

## Integración frontend

Usar api.put(`/api/incidentes/${id}/prioridad`, { prioridad }). El cliente existente
y CORS ya aceptan PUT; no hace falta agregar PATCH. Sustituir el incidente local
con la respuesta y refrescar las listas pertinentes. Habilitar el selector para
OPERADOR y estados PENDIENTE/EN_ATENCION; bloquear durante envío. Ante 409,
mostrar message y volver a consultar el detalle, pues el estado pudo cambiar.

Para probar localmente: cambiar a esta rama y reiniciar el backend con
./gradlew bootRun (gradlew.bat bootRun en Windows). Mantener VITE_API_URL local
según el entorno de prueba. No conectar al endpoint de Render hasta integrar,
desplegar y verificar expresamente esta versión.

## Validación

./gradlew test bootJar: pruebas HTTP de prioridades, estados, JWT, rol actual,
validaciones, respuestas y preflight PUT con Authorization desde Vercel.

Prueba opcional PostgreSQL: RV_DB_TESTS=true, TEST_CIUDADANO_EMAIL y
TEST_OPERADOR_EMAIL de cuentas existentes; ./gradlew test --tests '*PrioridadPostgresTest'.
Lee la conexión existente desde .env y deshabilita inicialización de SQL.
Genera solo fixtures temporales (tipo, reporte, servicio, tipo de unidad,
unidad y asignación), usa los triggers reales para pasar a atención/finalizado,
y comprueba el rollback de todas las filas. Las secuencias pueden avanzar.
Verifica lectura con otra instancia del repository y conservación de campos.
No es una prueba de concurrencia con dos conexiones ni un reinicio de proceso.
No se modificó el esquema ni se dejaron filas de prueba guardadas.
