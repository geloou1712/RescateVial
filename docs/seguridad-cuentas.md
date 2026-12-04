# Seguridad de registro y cuentas actuales

Rama local `fix/seguridad-cuentas`, desde origin/develop `5299eb6`.
No modifica rutas ni formas de respuestas exitosas ni contraseñas existentes.

## Registro público

`POST /api/auth/registro`, Content-Type application/json, sin JWT:

```json
{"name":"Ana Prueba","email":"ana@example.invalid","password":"clave123","role":"ciudadano"}
```

name, email y password siguen siendo obligatorios; email válido y contraseña
de al menos 6 caracteres. role puede omitirse, ser null o una cadena en blanco:
en todos esos casos significa CIUDADANO. Se normaliza role con trim y mayúsculas;
`ciudadano`, `CIUDADANO` y ` ciudadano ` son compatibles. Cualquier otro valor,
incluidos operador, administrador, admin y roles desconocidos, devuelve 403:
`El registro público solo permite cuentas de ciudadano`. Nunca se utiliza un
rol operativo enviado por el cliente. No se convierte silenciosamente un rol
prohibido en ciudadano. El INSERT siempre usa la constante CIUDADANO.

Se conserva trim de name y email, email en minúsculas y contraseña sin recortar.
La validación DTO de email se ejecuta antes de trim: Front debe enviar el email
ya sin espacios exteriores. No se cambia el hash BCrypt ni las credenciales
existentes. Campos adicionales no conceden rol ni estado.

Se bloquea el rol CIUDADANO activo hasta confirmar el registro. Si está inactivo
o no existe: 403, `El rol CIUDADANO está inactivo o no existe`.

Respuesta 201 con el formato existente, sin contraseña/hash:

```json
{"id":25,"name":"Ana Prueba","email":"ana@example.invalid","role":"ciudadano","roles":["ciudadano"]}
```

El alta de operadores y administradores permanece en POST /api/usuarios con JWT
de ADMINISTRADOR y su DTO administrativo existente; no se publica un mecanismo
nuevo de altas ni se amplían sus permisos. Front debe quitar el selector del
registro público y enviar solo name, email, password y role:'ciudadano'.

## JWT y cuenta actual

El interceptor conserva validación criptográfica/expiración del JWT y las
anotaciones RequiereRol. En todas las rutas protegidas mapeadas /api/**, incluidas
lecturas y GET /api/auth/yo, consulta usuarios y roles actuales en PostgreSQL:
la cuenta y el rol deben estar ACTIVO y nombre_rol debe coincidir exactamente
con el role del JWT. Desactivación, borrado o cambio de rol impiden el acceso
con un token anterior: 403, `La cuenta no está activa o su rol cambió`.

No se sustituye el rol del token por el nuevo para conceder permisos: un token
obsoleto no obtiene ni conserva privilegios. Tras un cambio de rol autorizado
se requiere volver a iniciar sesión para recibir el token correspondiente.
No se agrega lista de revocación, cambio de secreto ni cierre global de sesión;
la comprobación consulta PostgreSQL en cada petición, sin caché de cuenta.

Permanecen públicos login, registro, /api/health y /api/health/**. OPTIONS y
preflight no exigen JWT ni consulta de cuenta. Se conservan orígenes CORS
configurados y encabezados de respuesta para errores 401/403/503 desde origen
permitido. El origen ajeno sigue rechazado.

Precedencia protegida: JWT, permiso de anotación de ruta, cuenta actual, DTO y
validaciones del módulo. El nuevo 403 de cuenta puede preceder al 400 de cuerpo
inválido o al mensaje específico anterior de un servicio. Propiedad y reglas
transaccionales de incidentes y asignaciones permanecen vigentes.

## Login y perfil

`POST /api/auth/login` conserva email, password y role opcional; 200 devuelve
token y user como antes. Una contraseña incorrecta/cuenta inexistente es 401:
`Email o password incorrectos`. Con contraseña correcta, cuenta inactiva es
403 `La cuenta está inactiva`; rol inactivo o rol cambiado concurrentemente
respecto de la lectura de credenciales es 403 `La cuenta no está activa o su rol cambió`.
Un role pedido que no corresponde conserva 403 `Esta cuenta no tiene el rol <rol>`.
La cuenta y rol se revalidan/bloquean antes de emitir el JWT.

GET /api/auth/yo conserva UsuarioResponse. Cuenta eliminada/inactiva, rol
inactivo o cambiado ya no devuelve perfil con el token antiguo: 403 uniforme,
en vez del antiguo 401 de cuenta inexistente. El 401 queda para JWT
faltante/inválido/vencido. Front debe tratar también ese 403 de cuenta como
sesión que no puede seguir usando el token; no borrar sesión automáticamente
ante cualquier 403 de permisos ni ante 503.

## Errores y base no disponible

Los errores de API conservan JSON con message y fecha, estado, error, mensaje,
ruta. No se exponen SQL, contraseñas, hashes o tokens en estos mensajes.

| HTTP | Caso | message |
| --- | --- | --- |
| 400 | validación del registro | El campo name es obligatorio / El campo email es obligatorio / El email no es válido / El campo password es obligatorio / El password debe tener al menos 6 caracteres |
| 400 | cuerpo/JSON inválido | El cuerpo de la solicitud falta o contiene JSON inválido |
| 401 | falta Bearer en ruta protegida | Falta el token en el header Authorization |
| 401 | JWT inválido/vencido | Token inválido o vencido |
| 401 | login inválido | Email o password incorrectos |
| 403 | rol público prohibido | El registro público solo permite cuentas de ciudadano |
| 403 | rol ciudadano no disponible al registrar | El rol CIUDADANO está inactivo o no existe |
| 403 | permiso insuficiente de ruta | No tienes permiso para esta acción |
| 403 | cuenta/rol ya no válidos | La cuenta no está activa o su rol cambió |
| 403 | cuenta inactiva al login | La cuenta está inactiva |
| 403 | role de login no corresponde | Esta cuenta no tiene el rol <rol> |
| 409 | email duplicado al registrar | Ya existe una cuenta con ese email |
| 409 | restricción SQL concurrente | Los datos ya existen o no cumplen las restricciones de la base |
| 503 | consulta/bloqueo/escritura de base fallida | No se pudo completar la operación en la base de datos. Intenta de nuevo |

Un fallo de PostgreSQL no se convierte en autorización ni en credenciales
incorrectas: se devuelve 503 y no se ejecuta el controlador protegido.
No hay garantía de un orden entre varios errores DTO simultáneos.

## Transacciones y límites

El interceptor comprueba la cuenta al entrar; no retiene una transacción durante
toda la respuesta HTTP. Las escrituras de incidentes/asignaciones mantienen sus
guardas existentes con FOR SHARE de usuario/rol dentro de la transacción.
Las altas administrativas, catálogo de tipos y altas de unidades/servicios
repiten ahora la guarda en su servicio transaccional antes de escribir.
Si desactivación/cambio de rol gana antes de esa guarda, la escritura se rechaza;
si gana la escritura, el cambio espera hasta el commit. Un acceso de lectura ya
validado puede terminar mientras otra transacción cambia la cuenta; las
siguientes peticiones vuelven a consultar el estado actual. /yo también revalida
dentro de su transacción.

No se migran los módulos de unidades y servicios de apoyo: sus altas generales
siguen en memoria y sus permisos HTTP existentes se conservan. El bloqueo de
cuenta no convierte esas listas en persistencia transaccional ni añade rollback
de memoria. No se modifican datos de producción ni esquema/triggers SQL.

## Verificación y publicación

Pruebas HTTP sin servidor y pruebas PostgreSQL exclusivamente locales:

```powershell
.\scripts\probar-estados-local.ps1 -PostgresBin '../tmp/postgres-estados/pgsql/bin'
```

Conexión fija 127.0.0.1:55439/rescatevial_estados_test; importación .env vacía,
RV_LOCAL_DB_TESTS=true y RV_DB_TESTS=false. No se arranca en 8080 ni se usan
cuentas reales. La rama queda solo local: el usuario hará commits/push/PR/merges
y autorizará el despliegue. Front debe esperar integración y comprobación de
main en Render antes de asumir publicada esta protección.

Verificación del 4 de diciembre de 2026: test y bootJar completados con BUILD
SUCCESSFUL. Suite completa: 167 pruebas, 160 aprobadas, 7 remotas omitidas y
cero fallos. Nuevas: 11 HTTP en SeguridadCuentasHttpTest y 11 PostgreSQL real
en SeguridadCuentasLocalPostgresTest. Se cubren registro compatible/prohibido,
contraseña sin recortar, altas administrativas y login de los tres roles,
25 combinaciones de método/ruta protegida, perfil, JWT, CORS, errores de base,
cuentas inactivas/eliminadas, cambio de rol y rol inactivo. Las carreras SQL usan
conexiones independientes y comprueban que desactivar cuenta, cambiar rol o
desactivar el rol espere al commit de la operación autorizada. Las mutaciones
de roles globales de la base local se revierten; los fixtures nuevos son solo
locales. La suite anterior de reportes/asignaciones/prioridad/edición/cierre
también pasó. Informe repetible en build/reports/tests/test/index.html.

Las pruebas aisladas anteriores usan CuentaAutorizadaTest para simular únicamente
la nueva puerta de cuenta; las pruebas nuevas sí ejercen esa puerta, y las SQL
usan las guardas/repositorios reales. No se omiten las regresiones locales.
