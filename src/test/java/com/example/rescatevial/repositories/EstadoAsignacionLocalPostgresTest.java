package com.example.rescatevial.repositories;

import com.example.rescatevial.dto.*;
import com.example.rescatevial.models.*;
import com.example.rescatevial.services.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// URL fija a base de pruebas local. No importa .env ni admite una URL de Neon.
@SpringBootTest(properties={"spring.config.import=", "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test",
        "spring.datasource.username=rv_test", "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.connection-timeout=5000",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '5s'",
        "jwt.secreto=secreto-ficticio-exclusivo-postgres-local", "jwt.expiracion-horas=1"})
@EnabledIfEnvironmentVariable(named="RV_LOCAL_DB_TESTS",matches="true")
class EstadoAsignacionLocalPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AsignacionService servicio;
    @Autowired AsignacionRepository asignaciones;
    @Autowired IncidenteRepository incidentes;
    @Autowired UnidadDisponibilidadRepository unidades;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    @Autowired PlatformTransactionManager transactionManager;
    MockMvc mvc;
    long ciudadanoId,tipoId,servicioId,tipoUnidadId,incidenteId,unidadId,asignacionId;
    UsuarioToken operador,otroOperador;
    @BeforeEach void preparar() {
        assertEquals("rescatevial_estados_test",jdbc.queryForObject("SELECT current_database()",String.class));
        assertEquals("127.0.0.1",jdbc.queryForObject("SELECT host(inet_server_addr())",String.class));
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        ciudadanoId=usuario("CIUDADANO");
        operador=new UsuarioToken(Math.toIntExact(usuario("OPERADOR")),"OPERADOR");
        otroOperador=new UsuarioToken(Math.toIntExact(usuario("OPERADOR")),"OPERADOR");
        tipoId=jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "LOCAL-"+UUID.randomUUID(),"Tipo ficticio local");
        servicioId=jdbc.queryForObject("INSERT INTO public.servicios_apoyo (nombre,descripcion,telefono) VALUES (?,?,?) RETURNING id",Long.class,
                "Servicio ficticio local","Prueba local","000");
        tipoUnidadId=jdbc.queryForObject("INSERT INTO public.tipos_unidad (nombre) VALUES (?) RETURNING id",Long.class,"LOCAL-"+UUID.randomUUID());
        incidenteId=incidente();unidadId=unidad();
        asignacionId=servicio.crear(new CrearAsignacionDTO(incidenteId,unidadId),operador).id();
    }
    long usuario(String rol) {
        return jdbc.queryForObject("INSERT INTO public.usuarios (nombre,correo,contrasena_hash,id_rol) VALUES (?,?,?,(SELECT id_rol FROM public.roles WHERE nombre_rol=?)) RETURNING id",
                Long.class,"Cuenta ficticia local",UUID.randomUUID()+"@example.invalid","sin-login",rol);
    }
    long incidente() {
        long id=jdbc.queryForObject("INSERT INTO public.incidentes (usuario_id,tipo_incidente_id,descripcion,latitud,longitud) VALUES (?,?,?,0,0) RETURNING id",Long.class,
                ciudadanoId,tipoId,"PRUEBA LOCAL ESTADOS");
        jdbc.update("UPDATE public.incidentes SET prioridad='ALTA' WHERE id=?",id);return id;
    }
    long unidad() {
        return jdbc.queryForObject("INSERT INTO public.unidades (nombre,codigo_unidad,tipo_unidad_id,servicio_apoyo_id) VALUES (?,?,?,?) RETURNING id",Long.class,
                "Unidad ficticia local",UUID.randomUUID().toString().substring(0,25),tipoUnidadId,servicioId);
    }
    Asignacion cambiar(long id,String estado,String motivo,UsuarioToken actor) {
        return servicio.actualizarEstado(id,new ActualizarEstadoAsignacionDTO(estado,motivo),actor);
    }
    String bearer(UsuarioToken actor) {
        return "Bearer "+jwt.crearToken(new Usuario(actor.id(),"Prueba","test@example.invalid","sin-login","ACTIVO",actor.role()));
    }
    boolean disponible(long unidad) { return unidades.listarDisponibles().stream().anyMatch(u->u.id()==unidad); }
    void conflicto(Callable<?> operacion,String message) {
        var error=assertThrows(ResponseStatusException.class,operacion::call);
        assertEquals(409,error.getStatusCode().value());assertEquals(message,error.getReason());
    }
    record Resultado(int status,Asignacion asignacion) {}
    Resultado ejecutar(Callable<Asignacion> tarea,int exito) throws Exception {
        try { return new Resultado(exito,tarea.call()); }
        catch(ResponseStatusException e) { return new Resultado(e.getStatusCode().value(),null); }
    }
    List<Resultado> carrera(Callable<Asignacion> a,int exitoA,Callable<Asignacion> b,int exitoB) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var listos=new CountDownLatch(2);var salida=new CountDownLatch(1);
        try {
            Future<Resultado> uno=pool.submit(()->{listos.countDown();assertTrue(salida.await(5,TimeUnit.SECONDS));return ejecutar(a,exitoA);});
            Future<Resultado> dos=pool.submit(()->{listos.countDown();assertTrue(salida.await(5,TimeUnit.SECONDS));return ejecutar(b,exitoB);});
            assertTrue(listos.await(5,TimeUnit.SECONDS));salida.countDown();
            return List.of(uno.get(15,TimeUnit.SECONDS),dos.get(15,TimeUnit.SECONDS));
        } finally { salida.countDown();pool.shutdownNow(); }
    }
    @Test void inicioYFinalizacionPersistenLiberanYConservanIncidenteAbierto() throws Exception {
        Asignacion antes=asignaciones.buscarPorId(asignacionId).orElseThrow();assertFalse(disponible(unidadId));
        mvc.perform(put("/api/asignaciones/"+asignacionId+"/estado").header("Authorization",bearer(otroOperador)).contentType("application/json").content("{\"estado\":\"EN_ATENCION\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("EN_ATENCION"));
        assertFalse(disponible(unidadId));
        cambiar(asignacionId,"FINALIZADA",null,otroOperador);
        Asignacion despues=new AsignacionRepository(jdbc).buscarPorId(asignacionId).orElseThrow();
        assertEquals("FINALIZADA",despues.estado());assertEquals(antes.operadorId(),despues.operadorId());
        assertEquals(antes.incidenteId(),despues.incidenteId());assertEquals(antes.unidadId(),despues.unidadId());
        assertEquals(antes.fechaHoraAsignacion(),despues.fechaHoraAsignacion());assertNull(despues.motivoCancelacion());
        assertTrue(disponible(unidadId));assertEquals("EN_ATENCION",incidentes.buscarPorId(incidenteId).orElseThrow().estado());
        assertEquals(1,asignaciones.listarPorIncidente(incidenteId).size());
        conflicto(()->cambiar(asignacionId,"FINALIZADA",null,operador),"La asignación ya está cerrada");
    }
    @Test void cancelaDesdeAmbosEstadosConservandoMotivoEHistorial() {
        for(boolean iniciar:List.of(false,true)) {
            long u=unidad();long a=servicio.crear(new CrearAsignacionDTO(incidenteId,u),operador).id();
            if(iniciar)cambiar(a,"EN_ATENCION",null,operador);
            cambiar(a,"CANCELADA","  Motivo de prueba  ",otroOperador);
            Asignacion guardada=asignaciones.buscarPorId(a).orElseThrow();assertEquals("CANCELADA",guardada.estado());
            assertEquals("Motivo de prueba",guardada.motivoCancelacion());assertTrue(disponible(u));
            conflicto(()->cambiar(a,"EN_ATENCION",null,operador),"La asignación ya está cerrada");
        }
        assertEquals("EN_ATENCION",incidentes.buscarPorId(incidenteId).orElseThrow().estado());
    }
    @Test void motivosInvalidosYTransicionesProhibidasNoEscriben() throws Exception {
        mvc.perform(put("/api/asignaciones/"+asignacionId+"/estado").header("Authorization",bearer(operador)).contentType("application/json").content("{\"estado\":\"CANCELADA\",\"motivoCancelacion\":\"   \"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El motivo de cancelación es obligatorio"));
        conflicto(()->cambiar(asignacionId,"FINALIZADA",null,operador),"Transición de asignación no permitida");
        assertEquals("ASIGNADA",asignaciones.buscarPorId(asignacionId).orElseThrow().estado());assertFalse(disponible(unidadId));
        cambiar(asignacionId,"EN_ATENCION",null,operador);
        conflicto(()->cambiar(asignacionId,"EN_ATENCION",null,operador),"Transición de asignación no permitida");
    }
    @Test void rolYCuentasActualesSeCompruebanEnBase() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) {
            var actor=new UsuarioToken(Math.toIntExact(usuario(rol)),rol);
            mvc.perform(put("/api/asignaciones/"+asignacionId+"/estado").header("Authorization",bearer(actor)).contentType("application/json").content("{\"estado\":\"EN_ATENCION\"}"))
                    .andExpect(status().isForbidden());
        }
        jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",operador.id());
        mvc.perform(put("/api/asignaciones/"+asignacionId+"/estado").header("Authorization",bearer(operador)).contentType("application/json").content("{\"estado\":\"EN_ATENCION\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        jdbc.update("UPDATE public.usuarios SET estado='ACTIVO',id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='CIUDADANO') WHERE id=?",operador.id());
        mvc.perform(put("/api/asignaciones/"+asignacionId+"/estado").header("Authorization",bearer(operador)).contentType("application/json").content("{\"estado\":\"EN_ATENCION\"}"))
                .andExpect(status().isForbidden());
        assertEquals("ASIGNADA",asignaciones.buscarPorId(asignacionId).orElseThrow().estado());
    }
    @Test void unidadFueraDeServicioPuedeCerrarAtencionPeroNoQuedaDisponible() {
        jdbc.update("UPDATE public.unidades SET estado='FUERA_DE_SERVICIO' WHERE id=?",unidadId);
        cambiar(asignacionId,"CANCELADA","Avería de la unidad",operador);
        assertFalse(disponible(unidadId));assertEquals("FUERA_DE_SERVICIO",unidades.bloquearUnidad(unidadId).orElseThrow().estado());
    }
    @Test void carrerasDeCierreSoloUnaGanaYNoReabrenHistorial() throws Exception {
        cambiar(asignacionId,"EN_ATENCION",null,operador);
        var resultados=carrera(()->cambiar(asignacionId,"FINALIZADA",null,operador),200,
                ()->cambiar(asignacionId,"CANCELADA","Decisión concurrente",otroOperador),200);
        assertEquals(List.of(200,409),resultados.stream().map(Resultado::status).sorted().toList());
        var ganador=resultados.stream().filter(r->r.status()==200).findFirst().orElseThrow().asignacion();
        var actual=asignaciones.buscarPorId(asignacionId).orElseThrow();assertEquals(ganador.estado(),actual.estado());
        assertEquals(ganador.motivoCancelacion(),actual.motivoCancelacion());assertTrue(disponible(unidadId));
        assertEquals("EN_ATENCION",incidentes.buscarPorId(incidenteId).orElseThrow().estado());
    }
    @Test void dosIniciosConcurrentesSoloUnoCambiaEstado() throws Exception {
        var r=carrera(()->cambiar(asignacionId,"EN_ATENCION",null,operador),200,()->cambiar(asignacionId,"EN_ATENCION",null,otroOperador),200);
        assertEquals(List.of(200,409),r.stream().map(Resultado::status).sorted().toList());
        assertEquals("EN_ATENCION",asignaciones.buscarPorId(asignacionId).orElseThrow().estado());assertFalse(disponible(unidadId));
    }
    @Test void dosIncidentesNoPuedenTomarLaMismaUnidad() throws Exception {
        long u=unidad(),i1=incidente(),i2=incidente();
        var r=carrera(()->servicio.crear(new CrearAsignacionDTO(i1,u),operador),201,
                ()->servicio.crear(new CrearAsignacionDTO(i2,u),otroOperador),201);
        assertEquals(List.of(201,409),r.stream().map(Resultado::status).sorted().toList());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM public.asignaciones WHERE unidad_id=? AND estado IN ('ASIGNADA','EN_ATENCION')",Integer.class,u));
    }
    @Test void cancelacionYReasignacionConcurrentesNoDuplicanActivas() throws Exception {
        long otroIncidente=incidente();
        var r=carrera(()->cambiar(asignacionId,"CANCELADA","Liberación concurrente",operador),200,
                ()->servicio.crear(new CrearAsignacionDTO(otroIncidente,unidadId),otroOperador),201);
        assertEquals(200,r.get(0).status());assertTrue(Set.of(201,409).contains(r.get(1).status()));
        if(r.get(1).status()==409)servicio.crear(new CrearAsignacionDTO(otroIncidente,unidadId),otroOperador);
        assertEquals("CANCELADA",asignaciones.buscarPorId(asignacionId).orElseThrow().estado());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM public.asignaciones WHERE unidad_id=? AND estado IN ('ASIGNADA','EN_ATENCION')",Integer.class,unidadId));
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM public.asignaciones WHERE unidad_id=?",Integer.class,unidadId));
    }
    @Test void cierreManualConcurrenteRespetaAsignacionActiva() throws Exception {
        cambiar(asignacionId,"EN_ATENCION",null,operador);
        var pool=Executors.newFixedThreadPool(2);var salida=new CountDownLatch(1);
        try {
            var fin=pool.submit(()->{assertTrue(salida.await(5,TimeUnit.SECONDS));return ejecutar(()->cambiar(asignacionId,"FINALIZADA",null,operador),200);});
            var cierre=pool.submit(()->{assertTrue(salida.await(5,TimeUnit.SECONDS));
                try { new TransactionTemplate(transactionManager).execute(s->{
                    incidentes.buscarPorIdParaActualizar(incidenteId).orElseThrow();
                    jdbc.update("UPDATE public.incidentes SET estado='FINALIZADO' WHERE id=?",incidenteId);return null;});return 200;
                }catch(DataIntegrityViolationException e){return 409;}});
            salida.countDown();assertEquals(200,fin.get(15,TimeUnit.SECONDS).status());int codigo=cierre.get(15,TimeUnit.SECONDS);
            assertTrue(Set.of(200,409).contains(codigo));assertEquals("FINALIZADA",asignaciones.buscarPorId(asignacionId).orElseThrow().estado());
            assertEquals(codigo==200?"FINALIZADO":"EN_ATENCION",incidentes.buscarPorId(incidenteId).orElseThrow().estado());
        } finally {salida.countDown();pool.shutdownNow();}
    }
}
