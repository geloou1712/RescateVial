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
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Conexión fija local: jamás importa .env ni admite una URL remota.
@SpringBootTest(properties={"spring.config.import=", "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test",
        "spring.datasource.username=rv_test", "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.connection-timeout=5000",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '5s'",
        "jwt.secreto=secreto-ficticio-exclusivo-postgres-local", "jwt.expiracion-horas=1"})
@EnabledIfEnvironmentVariable(named="RV_LOCAL_DB_TESTS",matches="true")
class CierreIncidenteLocalPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired IncidenteService incidentes;
    @Autowired IncidenteRepository repo;
    @Autowired AsignacionService asignaciones;
    @Autowired AsignacionRepository repoAsignaciones;
    @Autowired UnidadDisponibilidadRepository unidades;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    MockMvc mvc;
    UsuarioToken operador,otroOperador;
    long ciudadanoId,tipoId,servicioId,tipoUnidadId,incidenteId;

    @BeforeEach void preparar() {
        assertEquals("rescatevial_estados_test",jdbc.queryForObject("SELECT current_database()",String.class));
        assertEquals("127.0.0.1",jdbc.queryForObject("SELECT host(inet_server_addr())",String.class));
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        ciudadanoId=usuario("CIUDADANO");
        operador=new UsuarioToken(Math.toIntExact(usuario("OPERADOR")),"OPERADOR");
        otroOperador=new UsuarioToken(Math.toIntExact(usuario("OPERADOR")),"OPERADOR");
        tipoId=jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "CIERRE-LOCAL-"+UUID.randomUUID(),"Tipo ficticio local");
        servicioId=jdbc.queryForObject("INSERT INTO public.servicios_apoyo (nombre,descripcion,telefono) VALUES (?,?,?) RETURNING id",Long.class,
                "Servicio ficticio cierre","Prueba local","000");
        tipoUnidadId=jdbc.queryForObject("INSERT INTO public.tipos_unidad (nombre) VALUES (?) RETURNING id",Long.class,"CIERRE-LOCAL-"+UUID.randomUUID());
        incidenteId=incidente();
    }
    long usuario(String rol) {
        return jdbc.queryForObject("INSERT INTO public.usuarios (nombre,correo,contrasena_hash,id_rol) VALUES (?,?,?,(SELECT id_rol FROM public.roles WHERE nombre_rol=?)) RETURNING id",
                Long.class,"Cuenta ficticia cierre",UUID.randomUUID()+"@example.invalid","sin-login",rol);
    }
    long incidente() {
        return jdbc.queryForObject("INSERT INTO public.incidentes (usuario_id,tipo_incidente_id,descripcion,latitud,longitud) VALUES (?,?,?,19.4326,-99.1332) RETURNING id",Long.class,
                ciudadanoId,tipoId,"PRUEBA LOCAL CIERRE");
    }
    long unidad() {
        return jdbc.queryForObject("INSERT INTO public.unidades (nombre,codigo_unidad,tipo_unidad_id,servicio_apoyo_id) VALUES (?,?,?,?) RETURNING id",Long.class,
                "Unidad ficticia cierre",UUID.randomUUID().toString().substring(0,25),tipoUnidadId,servicioId);
    }
    Asignacion asignar(long incidente,long unidad) {
        jdbc.update("UPDATE public.incidentes SET prioridad='MEDIA' WHERE id=?",incidente);
        return asignaciones.crear(new CrearAsignacionDTO(incidente,unidad),operador);
    }
    Asignacion atender(long asignacion,String destino) {
        if("FINALIZADA".equals(destino))asignaciones.actualizarEstado(asignacion,new ActualizarEstadoAsignacionDTO("EN_ATENCION",null),operador);
        return asignaciones.actualizarEstado(asignacion,new ActualizarEstadoAsignacionDTO(destino,"CANCELADA".equals(destino)?"Motivo ficticio":null),operador);
    }
    Incidente cerrar(long id,String destino,String motivo,UsuarioToken actor) {
        return incidentes.actualizarEstado(id,new ActualizarEstadoIncidenteDTO(destino,motivo),actor);
    }
    String bearer(UsuarioToken actor) {
        return "Bearer "+jwt.crearToken(new Usuario(actor.id(),"Prueba","test@example.invalid","sin-login","ACTIVO",actor.role()));
    }
    void conflicto(Callable<?> accion,String message) {
        var error=assertThrows(ResponseStatusException.class,accion::call);
        assertEquals(409,error.getStatusCode().value());assertEquals(message,error.getReason());
    }
    List<Integer> carrera(Callable<?> a,int codigoA,Callable<?> b,int codigoB) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var listos=new CountDownLatch(2);var salida=new CountDownLatch(1);
        try {
            var uno=pool.submit(()->ejecutarCarrera(a,codigoA,listos,salida));
            var dos=pool.submit(()->ejecutarCarrera(b,codigoB,listos,salida));
            assertTrue(listos.await(5,TimeUnit.SECONDS));salida.countDown();
            return List.of(uno.get(15,TimeUnit.SECONDS),dos.get(15,TimeUnit.SECONDS));
        } finally {salida.countDown();pool.shutdownNow();}
    }
    int ejecutarCarrera(Callable<?> accion,int codigo,CountDownLatch listos,CountDownLatch salida) throws Exception {
        listos.countDown();assertTrue(salida.await(5,TimeUnit.SECONDS));
        try {accion.call();return codigo;}catch(ResponseStatusException e){return e.getStatusCode().value();}
    }

    @Test void cancelaPendienteSinPrioridadYConservaTodoElReporte() throws Exception {
        var antes=repo.buscarPorId(incidenteId).orElseThrow();
        mvc.perform(put("/api/incidentes/"+incidenteId+"/estado").header("Authorization",bearer(operador))
                .contentType("application/json").content("{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"  Ya no requiere apoyo  \",\"usuarioId\":999,\"descripcion\":\"alterado\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CANCELADO"))
                .andExpect(jsonPath("$.motivoCancelacion").value("Ya no requiere apoyo"));
        var despues=repo.buscarPorId(incidenteId).orElseThrow();
        assertEquals(new Incidente(antes.id(),antes.descripcion(),antes.latitud(),antes.longitud(),antes.prioridad(),"CANCELADO",
                antes.usuarioId(),antes.tipoIncidenteId(),antes.fechaHoraReporte(),"Ya no requiere apoyo"),despues);
        assertTrue(repoAsignaciones.listarPorIncidente(incidenteId).isEmpty());
        conflicto(()->cerrar(incidenteId,"CANCELADO","Motivo nuevo",operador),"El incidente ya está cerrado");
        assertEquals(despues,repo.buscarPorId(incidenteId).orElseThrow());
    }
    @Test void finalizaConHistorialMixtoSinTocarAsignacionesNiUnidades() {
        long u1=unidad(),u2=unidad();
        var a1=asignar(incidenteId,u1);atender(a1.id(),"FINALIZADA");
        var a2=asignar(incidenteId,u2);atender(a2.id(),"CANCELADA");
        var historial=repoAsignaciones.listarPorIncidente(incidenteId);
        var antes=repo.buscarPorId(incidenteId).orElseThrow();
        var cerrado=cerrar(incidenteId,"FINALIZADO",null,otroOperador);
        assertEquals(new Incidente(antes.id(),antes.descripcion(),antes.latitud(),antes.longitud(),antes.prioridad(),"FINALIZADO",
                antes.usuarioId(),antes.tipoIncidenteId(),antes.fechaHoraReporte(),null),cerrado);
        assertEquals(historial,repoAsignaciones.listarPorIncidente(incidenteId));
        assertTrue(unidades.listarDisponibles().stream().anyMatch(u->u.id()==u1));
        assertTrue(unidades.listarDisponibles().stream().anyMatch(u->u.id()==u2));
        conflicto(()->cerrar(incidenteId,"FINALIZADO",null,operador),"El incidente ya está cerrado");
        assertThrows(DataIntegrityViolationException.class,()->jdbc.update("DELETE FROM public.incidentes WHERE id=?",incidenteId));
        assertThrows(DataIntegrityViolationException.class,()->jdbc.update("UPDATE public.incidentes SET estado='EN_ATENCION' WHERE id=?",incidenteId));
    }
    @Test void asignadaYEnAtencionBloqueanAmbosCierresSinCambiarDatos() {
        long a=asignar(incidenteId,unidad()).id();
        for(boolean iniciar:List.of(false,true)) {
            if(iniciar)atender(a,"EN_ATENCION");
            var antes=repo.buscarPorId(incidenteId).orElseThrow();
            conflicto(()->cerrar(incidenteId,"FINALIZADO",null,operador),"Hay asignaciones activas; no se puede cerrar el incidente");
            conflicto(()->cerrar(incidenteId,"CANCELADO","Razón",operador),"Hay asignaciones activas; no se puede cerrar el incidente");
            assertEquals(antes,repo.buscarPorId(incidenteId).orElseThrow());
        }
    }
    @Test void ningunaFinalizadaImpideFinalizarPeroPermiteCancelarEnAtencion() {
        conflicto(()->cerrar(incidenteId,"FINALIZADO",null,operador),"Debe existir al menos una atención finalizada");
        long a=asignar(incidenteId,unidad()).id();atender(a,"CANCELADA");
        var historial=repoAsignaciones.listarPorIncidente(incidenteId);
        conflicto(()->cerrar(incidenteId,"FINALIZADO",null,operador),"Debe existir al menos una atención finalizada");
        assertEquals("CANCELADO",cerrar(incidenteId,"CANCELADO","Cierre sin atención efectiva",operador).estado());
        assertEquals(historial,repoAsignaciones.listarPorIncidente(incidenteId));
    }
    @Test void finalizadaNoCompensaOtraAsignacionActiva() {
        atender(asignar(incidenteId,unidad()).id(),"FINALIZADA");
        asignar(incidenteId,unidad());
        conflicto(()->cerrar(incidenteId,"FINALIZADO",null,operador),"Hay asignaciones activas; no se puede cerrar el incidente");
        assertEquals("EN_ATENCION",repo.buscarPorId(incidenteId).orElseThrow().estado());
    }
    @Test void cancelacionConAtencionFinalizadaEstaPermitidaSinActivas() {
        atender(asignar(incidenteId,unidad()).id(),"FINALIZADA");
        assertEquals("CANCELADO",cerrar(incidenteId,"CANCELADO","Decisión de cierre",otroOperador).estado());
        assertEquals("FINALIZADA",repoAsignaciones.listarPorIncidente(incidenteId).get(0).estado());
    }
    @Test void permisosSeCompruebanConCuentaYRolActuales() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) {
            var actor=new UsuarioToken(Math.toIntExact(usuario(rol)),rol);
            mvc.perform(put("/api/incidentes/"+incidenteId+"/estado").header("Authorization",bearer(actor)).contentType("application/json")
                    .content("{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"Prueba\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        }
        jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",operador.id());
        prohibido();
        jdbc.update("UPDATE public.usuarios SET estado='ACTIVO',id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='CIUDADANO') WHERE id=?",operador.id());
        prohibido();
        jdbc.update("UPDATE public.usuarios SET id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='OPERADOR') WHERE id=?",operador.id());
        // Desactivar el rol dentro de una transacción revertida no afecta otras pruebas/usuarios locales.
        var manager=new org.springframework.jdbc.support.JdbcTransactionManager(jdbc.getDataSource());
        new org.springframework.transaction.support.TransactionTemplate(manager).execute(s->{
            jdbc.update("UPDATE public.roles SET estado='INACTIVO' WHERE nombre_rol='OPERADOR'");
            var error=assertThrows(ResponseStatusException.class,()->cerrar(incidenteId,"CANCELADO","Prueba",operador));
            assertEquals(403,error.getStatusCode().value());s.setRollbackOnly();return null;
        });
        assertEquals("PENDIENTE",repo.buscarPorId(incidenteId).orElseThrow().estado());
    }
    void prohibido() throws Exception {
        mvc.perform(put("/api/incidentes/"+incidenteId+"/estado").header("Authorization",bearer(operador)).contentType("application/json")
                .content("{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"Prueba\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
    }
    @Test void dosCierresConcurrentesDanUnExitoYUnConflicto() throws Exception {
        atender(asignar(incidenteId,unidad()).id(),"FINALIZADA");
        var historial=repoAsignaciones.listarPorIncidente(incidenteId);
        var r=carrera(()->cerrar(incidenteId,"FINALIZADO",null,operador),200,
                ()->cerrar(incidenteId,"CANCELADO","Cierre concurrente",otroOperador),200);
        assertEquals(List.of(200,409),r.stream().sorted().toList());
        var guardado=repo.buscarPorId(incidenteId).orElseThrow();
        assertEquals(r.get(0)==200?"FINALIZADO":"CANCELADO",guardado.estado());
        assertEquals(r.get(0)==200?null:"Cierre concurrente",guardado.motivoCancelacion());
        assertEquals(historial,repoAsignaciones.listarPorIncidente(incidenteId));
    }
    @Test void cierreContraNuevaAsignacionNuncaDejaCerradoConActivas() throws Exception {
        // Varias carreras reales, cada una con un incidente nuevo y una unidad libre.
        for(int intento=0;intento<4;intento++) {
            long i=incidente(),u=unidad();jdbc.update("UPDATE public.incidentes SET prioridad='ALTA' WHERE id=?",i);
            var r=carrera(()->cerrar(i,"CANCELADO","Cierre concurrente",operador),200,
                    ()->asignaciones.crear(new CrearAsignacionDTO(i,u),otroOperador),201);
            assertTrue(r.equals(List.of(200,409))||r.equals(List.of(409,201)),r.toString());
            var actual=repo.buscarPorId(i).orElseThrow();
            assertEquals(r.get(0)==200?"CANCELADO":"EN_ATENCION",actual.estado());
            assertEquals(r.get(1)==201,repo.tieneAsignacionesActivas(i));
        }
    }
    @Test void finalizarUltimaAtencionContraCierreSeSerializaYPermiteReconsulta() throws Exception {
        long a=asignar(incidenteId,unidad()).id();atender(a,"EN_ATENCION");
        var r=carrera(()->asignaciones.actualizarEstado(a,new ActualizarEstadoAsignacionDTO("FINALIZADA",null),operador),200,
                ()->cerrar(incidenteId,"FINALIZADO",null,otroOperador),200);
        assertEquals(200,r.get(0));assertTrue(Set.of(200,409).contains(r.get(1)));
        assertEquals("FINALIZADA",repoAsignaciones.buscarPorId(a).orElseThrow().estado());
        assertEquals(r.get(1)==200?"FINALIZADO":"EN_ATENCION",repo.buscarPorId(incidenteId).orElseThrow().estado());
        if(r.get(1)==409)assertEquals("FINALIZADO",cerrar(incidenteId,"FINALIZADO",null,otroOperador).estado());
    }
}
