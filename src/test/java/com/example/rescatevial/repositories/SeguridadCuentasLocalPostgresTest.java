package com.example.rescatevial.repositories;

import com.example.rescatevial.dto.*;
import com.example.rescatevial.models.*;
import com.example.rescatevial.services.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test",
        "spring.datasource.username=rv_test", "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.connection-timeout=5000",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '5s'",
        "jwt.secreto=secreto-ficticio-exclusivo-postgres-local", "jwt.expiracion-horas=1",
        "app.cors.origenes=https://rescatevialfr.vercel.app"})
@EnabledIfEnvironmentVariable(named="RV_LOCAL_DB_TESTS",matches="true")
class SeguridadCuentasLocalPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired UsuarioRepository usuarios;
    @Autowired CuentaRepository cuentas;
    @Autowired IncidenteService incidentes;
    @Autowired TipoIncidenteService tipos;
    @Autowired UsuarioService administrativos;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    @Autowired PlatformTransactionManager transactionManager;
    MockMvc mvc;
    static final String CLAVE="clave-ficticia-local-123";
    static final String HASH=new BCryptPasswordEncoder().encode(CLAVE);
    static final String ORIGEN="https://rescatevialfr.vercel.app";
    Usuario ciudadano,operador,admin;
    long tipo;
    @BeforeEach void preparar(){
        assertEquals("rescatevial_estados_test",jdbc.queryForObject("SELECT current_database()",String.class));
        assertEquals("127.0.0.1",jdbc.queryForObject("SELECT host(inet_server_addr())",String.class));
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        ciudadano=crearUsuario("CIUDADANO");operador=crearUsuario("OPERADOR");admin=crearUsuario("ADMINISTRADOR");
        tipo=jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "SEGURIDAD-LOCAL-"+UUID.randomUUID(),"Tipo ficticio local");
    }
    Usuario crearUsuario(String rol){
        int id=jdbc.queryForObject("INSERT INTO public.usuarios (nombre,correo,contrasena_hash,id_rol) VALUES (?,?,?,(SELECT id_rol FROM public.roles WHERE nombre_rol=?)) RETURNING id",
                Integer.class,"Cuenta ficticia seguridad",UUID.randomUUID()+"@example.invalid",HASH,rol);
        return usuarios.buscarPorId(id).orElseThrow();
    }
    UsuarioToken actor(Usuario u){return new UsuarioToken(u.id(),u.rol());}
    String bearer(Usuario u){return "Bearer "+jwt.crearToken(u);}
    static List<String> lecturas(){return List.of("/api/auth/yo","/api/usuarios","/api/usuarios/1","/api/incidentes","/api/incidentes/1",
            "/api/incidentes/pendientes","/api/asignaciones","/api/asignaciones/1","/api/unidades","/api/unidades/1",
            "/api/unidades/disponibles","/api/servicios-apoyo","/api/servicios-apoyo/1","/api/tipos-incidente","/api/tipos-incidente/1");}
    void bloqueaLecturas(String token) throws Exception {
        for(String path:lecturas())mvc.perform(get(path).header("Authorization",token).header("Origin",ORIGEN))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"))
                .andExpect(header().string("Access-Control-Allow-Origin",ORIGEN));
    }
    @Test void registroPublicoSoloCreaCiudadanosYGuardaHash() throws Exception {
        int antes=jdbc.queryForObject("SELECT COUNT(*) FROM public.usuarios",Integer.class);
        for(String rol:List.of("operador","ADMINISTRADOR","admin","inventado")){
            String body="{\"name\":\"Prueba\",\"email\":\""+UUID.randomUUID()+"@example.invalid\",\"password\":\"clave123\",\"role\":\""+rol+"\"}";
            mvc.perform(post("/api/auth/registro").contentType("application/json").content(body)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("El registro público solo permite cuentas de ciudadano"));
        }
        assertEquals(antes,jdbc.queryForObject("SELECT COUNT(*) FROM public.usuarios",Integer.class));
        String correo=UUID.randomUUID()+"@example.invalid";
        var nuevo=auth.registrar(new RegistroRequest(" Ana ",correo," clave123 "," CIUDADANO "));
        var guardado=usuarios.buscarPorId(nuevo.id()).orElseThrow();assertEquals("CIUDADANO",guardado.rol());assertEquals("ACTIVO",guardado.estado());
        assertTrue(new BCryptPasswordEncoder().matches(" clave123 ",guardado.contrasenaHash()));assertEquals("Ana",guardado.nombre());
    }
    @Test void altasOperativasSiguenEnModuloAdministrativoYLoginExistenteNoCambia() throws Exception {
        String correo=UUID.randomUUID()+"@example.invalid";
        String body="{\"nombre\":\"Operador local\",\"correo\":\""+correo+"\",\"telefono\":\"000\",\"rol\":\"OPERADOR\",\"estado\":\"ACTIVO\",\"password\":\"clave123\"}";
        mvc.perform(post("/api/usuarios").header("Authorization",bearer(admin)).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.rol").value("OPERADOR"));
        var login=auth.login(new LoginRequest(correo,"clave123","operador"));assertEquals("operador",login.user().role());
        for(Usuario u:List.of(ciudadano,operador,admin)){
            var respuesta=auth.login(new LoginRequest(u.correo(),CLAVE,u.rol().toLowerCase(Locale.ROOT)));
            assertEquals(u.rol(),jwt.leerToken("Bearer "+respuesta.token()).role());
            assertEquals(HASH,usuarios.buscarPorId(u.id()).orElseThrow().contrasenaHash());
        }
    }
    @Test void tokenAnteriorAInactivarCuentaNoPermiteNingunaLectura() throws Exception {
        String token=bearer(admin);jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",admin.id());bloqueaLecturas(token);
        var e=assertThrows(ResponseStatusException.class,()->auth.login(new LoginRequest(admin.correo(),CLAVE,null)));
        assertEquals(403,e.getStatusCode().value());assertEquals("La cuenta está inactiva",e.getReason());
    }
    @Test void tokenAnteriorACambiarRolNoConservaNiObtienePermisos() throws Exception {
        String token=bearer(admin);jdbc.update("UPDATE public.usuarios SET id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='OPERADOR') WHERE id=?",admin.id());
        bloqueaLecturas(token);
        var login=auth.login(new LoginRequest(admin.correo(),CLAVE,"operador"));assertEquals("operador",login.user().role());
        mvc.perform(get("/api/usuarios").header("Authorization","Bearer "+login.token())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
    }
    @Test void cuentaEliminadaNoConservaPerfilNiLecturas() throws Exception {
        String token=bearer(admin);jdbc.update("DELETE FROM public.usuarios WHERE id=?",admin.id());bloqueaLecturas(token);
    }
    @Test void rolInactivoBloqueaTokenLoginYRegistroYSeRevierteLocalmente(){
        new TransactionTemplate(transactionManager).execute(s->{
            try{
                jdbc.update("UPDATE public.roles SET estado='INACTIVO' WHERE nombre_rol='ADMINISTRADOR'");bloqueaLecturas(bearer(admin));
                var error=assertThrows(ResponseStatusException.class,()->auth.login(new LoginRequest(admin.correo(),CLAVE,null)));
                assertEquals("La cuenta no está activa o su rol cambió",error.getReason());
                jdbc.update("UPDATE public.roles SET estado='INACTIVO' WHERE nombre_rol='CIUDADANO'");
                mvc.perform(post("/api/auth/registro").contentType("application/json").content("{\"name\":\"Prueba\",\"email\":\"prueba@example.invalid\",\"password\":\"clave123\"}"))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("El rol CIUDADANO está inactivo o no existe"));
            }catch(Exception e){throw new RuntimeException(e);}finally{s.setRollbackOnly();}return null;
        });
        assertTrue(cuentas.bloquearRolActivo("ADMINISTRADOR"));assertTrue(cuentas.bloquearRolActivo("CIUDADANO"));
    }
    @Test void guardaTransaccionalRechazaCambioEntreInterceptorYServicio(){
        assertTrue(cuentas.cuentaActivaConRol(admin.id(),"ADMINISTRADOR"));
        jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",admin.id());
        int antes=jdbc.queryForObject("SELECT COUNT(*) FROM public.tipos_incidente",Integer.class);
        var e=assertThrows(ResponseStatusException.class,()->tipos.crear(new CrearTipoIncidenteDTO("NO CREAR","Prueba local"),actor(admin)));
        assertEquals(403,e.getStatusCode().value());assertEquals(antes,jdbc.queryForObject("SELECT COUNT(*) FROM public.tipos_incidente",Integer.class));
    }
    @Test void escrituraMantieneBloqueoContraDesactivacionDeCuenta() throws Exception {
        probarBloqueo(()->incidentes.crear(new CrearIncidenteDTO("PRUEBA SEGURIDAD",BigDecimal.ZERO,BigDecimal.ZERO,tipo),actor(ciudadano)),
                ()->{jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",ciudadano.id());return null;});
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM public.incidentes WHERE usuario_id=?",Integer.class,ciudadano.id()));
        mvc.perform(get("/api/auth/yo").header("Authorization",bearer(ciudadano))).andExpect(status().isForbidden());
    }
    @Test void altaDeCatalogoMantieneBloqueoContraCambioDeRol() throws Exception {
        probarBloqueo(()->tipos.crear(new CrearTipoIncidenteDTO("SEGURIDAD-LOCK-"+UUID.randomUUID(),"Prueba local"),actor(admin)),
                ()->{jdbc.update("UPDATE public.usuarios SET id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='CIUDADANO') WHERE id=?",admin.id());return null;});
        assertFalse(cuentas.cuentaActivaConRol(admin.id(),"ADMINISTRADOR"));
    }
    @Test void registroMantieneRolActivoHastaCommitSinDejarloInactivo() throws Exception {
        probarBloqueo(()->auth.registrar(new RegistroRequest("Prueba local",UUID.randomUUID()+"@example.invalid",CLAVE,null)),
                ()->new TransactionTemplate(transactionManager).execute(s->{
                    jdbc.update("UPDATE public.roles SET estado='INACTIVO' WHERE nombre_rol='CIUDADANO'");s.setRollbackOnly();return null;
                }));
        assertTrue(cuentas.bloquearRolActivo("CIUDADANO"));
    }
    @Test void loginBloqueaCuentaHastaEmitirTokenYDespuesEseTokenNoRetieneAcceso() throws Exception {
        probarBloqueo(()->auth.login(new LoginRequest(operador.correo(),CLAVE,null)),
                ()->{jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",operador.id());return null;});
        mvc.perform(get("/api/auth/yo").header("Authorization",bearer(operador))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
    }
    // Primero termina la operación dentro de una transacción que sigue abierta.
    // El cambio debe esperar en PostgreSQL hasta liberar el commit, con otra conexión.
    void probarBloqueo(Callable<?> escritura,Callable<?> cambio) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var validada=new CountDownLatch(1);var liberar=new CountDownLatch(1);var intenta=new CountDownLatch(1);
        try{
            var primera=pool.submit(()->new TransactionTemplate(transactionManager).execute(s->{
                try{var valor=escritura.call();validada.countDown();assertTrue(liberar.await(5,TimeUnit.SECONDS));return valor;}
                catch(Exception e){throw new RuntimeException(e);}
            }));
            assertTrue(validada.await(5,TimeUnit.SECONDS));var segunda=pool.submit(()->{intenta.countDown();return cambio.call();});
            assertTrue(intenta.await(5,TimeUnit.SECONDS));assertThrows(TimeoutException.class,()->segunda.get(200,TimeUnit.MILLISECONDS));
            liberar.countDown();assertNotNull(primera.get(10,TimeUnit.SECONDS));segunda.get(10,TimeUnit.SECONDS);
        }finally{liberar.countDown();pool.shutdownNow();}
    }
}
