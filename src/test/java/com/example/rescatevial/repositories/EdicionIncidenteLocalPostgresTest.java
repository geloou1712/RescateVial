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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// URL fija local, sin .env ni servidor HTTP/puerto 8080.
@SpringBootTest(properties={"spring.config.import=", "spring.sql.init.mode=never",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/rescatevial_estados_test",
        "spring.datasource.username=rv_test", "spring.datasource.password=",
        "spring.datasource.hikari.maximum-pool-size=6", "spring.datasource.hikari.connection-timeout=5000",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '5s'",
        "jwt.secreto=secreto-ficticio-exclusivo-postgres-local", "jwt.expiracion-horas=1"})
@EnabledIfEnvironmentVariable(named="RV_LOCAL_DB_TESTS",matches="true")
class EdicionIncidenteLocalPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired IncidenteService incidentes;
    @Autowired IncidenteRepository repo;
    @Autowired AsignacionService asignaciones;
    @Autowired AsignacionRepository repoAsignaciones;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    @Autowired PlatformTransactionManager transactionManager;
    MockMvc mvc;
    UsuarioToken ciudadano,otroCiudadano,operador;
    long tipoId,otroTipoId,incidenteId;
    @BeforeEach void preparar() {
        assertEquals("rescatevial_estados_test",jdbc.queryForObject("SELECT current_database()",String.class));
        assertEquals("127.0.0.1",jdbc.queryForObject("SELECT host(inet_server_addr())",String.class));
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        ciudadano=usuario("CIUDADANO");otroCiudadano=usuario("CIUDADANO");operador=usuario("OPERADOR");
        tipoId=tipo();otroTipoId=tipo();incidenteId=incidente();
    }
    UsuarioToken usuario(String rol) {
        long id=jdbc.queryForObject("INSERT INTO public.usuarios (nombre,correo,contrasena_hash,id_rol) VALUES (?,?,?,(SELECT id_rol FROM public.roles WHERE nombre_rol=?)) RETURNING id",
                Long.class,"Cuenta ficticia edición",UUID.randomUUID()+"@example.invalid","sin-login",rol);
        return new UsuarioToken(Math.toIntExact(id),rol);
    }
    long tipo() {
        return jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "EDICION-LOCAL-"+UUID.randomUUID(),"Tipo ficticio local");
    }
    long incidente() {
        return incidentes.crear(new CrearIncidenteDTO("REPORTE LOCAL ORIGINAL",new BigDecimal("19.4326"),new BigDecimal("-99.1332"),tipoId),ciudadano).id();
    }
    long unidad() {
        long servicio=jdbc.queryForObject("INSERT INTO public.servicios_apoyo (nombre,descripcion,telefono) VALUES ('Servicio ficticio edición','Prueba local','000') RETURNING id",Long.class);
        long tipo=jdbc.queryForObject("INSERT INTO public.tipos_unidad (nombre) VALUES (?) RETURNING id",Long.class,"EDICION-LOCAL-"+UUID.randomUUID());
        return jdbc.queryForObject("INSERT INTO public.unidades (nombre,codigo_unidad,tipo_unidad_id,servicio_apoyo_id) VALUES (?,?,?,?) RETURNING id",Long.class,
                "Unidad ficticia edición",UUID.randomUUID().toString().substring(0,25),tipo,servicio);
    }
    void priorizar(long id,String prioridad) {incidentes.actualizarPrioridad(id,new ActualizarPrioridadDTO(prioridad),operador);}
    EditarIncidenteDTO datos(String descripcion,String latitud,String longitud,long tipo) {
        return new EditarIncidenteDTO(descripcion,new BigDecimal(latitud),new BigDecimal(longitud),tipo);
    }
    EditarIncidenteDTO nuevos() {return datos("EDITADO LOCAL","20.123456","-100.654321",otroTipoId);}
    Incidente editar(EditarIncidenteDTO datos) {return incidentes.editar(incidenteId,datos,ciudadano);}
    String bearer(UsuarioToken actor) {
        return "Bearer "+jwt.crearToken(new Usuario(actor.id(),"Prueba","test@example.invalid","sin-login","ACTIVO",actor.role()));
    }
    String cuerpo(EditarIncidenteDTO d) {
        return "{\"descripcion\":\""+d.descripcion()+"\",\"latitud\":"+d.latitud()+",\"longitud\":"+d.longitud()+",\"tipoIncidenteId\":"+d.tipoIncidenteId()+"}";
    }
    Incidente guardado() {return repo.buscarPorId(incidenteId).orElseThrow();}
    void error(int codigo,String mensaje,Callable<?> accion) {
        var e=assertThrows(ResponseStatusException.class,accion::call);assertEquals(codigo,e.getStatusCode().value());assertEquals(mensaje,e.getReason());
    }
    record Resultado(int status,Object valor) {}
    List<Resultado> carrera(Callable<?> a,int exitoA,Callable<?> b,int exitoB) throws Exception {
        var pool=Executors.newFixedThreadPool(2);var listos=new CountDownLatch(2);var salida=new CountDownLatch(1);
        try {
            var uno=pool.submit(()->ejecutar(a,exitoA,listos,salida));var dos=pool.submit(()->ejecutar(b,exitoB,listos,salida));
            assertTrue(listos.await(5,TimeUnit.SECONDS));salida.countDown();return List.of(uno.get(15,TimeUnit.SECONDS),dos.get(15,TimeUnit.SECONDS));
        }finally{salida.countDown();pool.shutdownNow();}
    }
    Resultado ejecutar(Callable<?> accion,int exito,CountDownLatch listos,CountDownLatch salida) throws Exception {
        listos.countDown();assertTrue(salida.await(5,TimeUnit.SECONDS));
        try{return new Resultado(exito,accion.call());}catch(ResponseStatusException e){return new Resultado(e.getStatusCode().value(),null);}
    }
    @Test void actualizaSoloDatosPermitidosYGetDevuelveLoPersistido() throws Exception {
        priorizar(incidenteId,"ALTA");var antes=guardado();
        String json=cuerpo(nuevos()).replace("}",",\"id\":999,\"estado\":\"FINALIZADO\",\"usuarioId\":999,\"prioridad\":null,\"fechaHoraReporte\":\"1900-01-01T00:00:00Z\",\"motivoCancelacion\":\"Forzado\"}");
        mvc.perform(put("/api/incidentes/"+incidenteId).header("Authorization",bearer(ciudadano)).contentType("application/json").content(json))
                .andExpect(status().isOk()).andExpect(jsonPath("$.descripcion").value("EDITADO LOCAL"))
                .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.prioridad").value("ALTA"));
        var despues=guardado();assertEquals(new Incidente(antes.id(),"EDITADO LOCAL",20.123456,-100.654321,"ALTA","PENDIENTE",
                antes.usuarioId(),otroTipoId,antes.fechaHoraReporte(),null),despues);
        mvc.perform(get("/api/incidentes/"+incidenteId).header("Authorization",bearer(ciudadano))).andExpect(status().isOk())
                .andExpect(jsonPath("$.tipoIncidenteId").value(otroTipoId)).andExpect(jsonPath("$.latitud").value(20.123456));
        assertTrue(repoAsignaciones.listarPorIncidente(incidenteId).isEmpty());
    }
    @Test void peticionesIdenticasConservanFechaYPrioridadYDescripcionSeRecorta() {
        priorizar(incidenteId,"BAJA");var antes=guardado();var d=datos("  Texto recortado  ","0","0",tipoId);
        var uno=editar(d);var dos=editar(d);assertEquals(uno,dos);assertEquals("Texto recortado",dos.descripcion());
        assertEquals(antes.fechaHoraReporte(),dos.fechaHoraReporte());assertEquals("BAJA",dos.prioridad());
    }
    @Test void tipoActualInactivoONuevoInexistenteRechazaSinCambios() {
        var antes=guardado();jdbc.update("UPDATE public.tipos_incidente SET activo=FALSE WHERE id=?",tipoId);
        error(400,"El tipo de incidente no existe o está inactivo",()->editar(datos(antes.descripcion(),"19.4326","-99.1332",tipoId)));
        error(400,"El tipo de incidente no existe o está inactivo",()->editar(datos("No guardar","0","0",Long.MAX_VALUE)));
        assertEquals(antes,guardado());assertEquals(otroTipoId,editar(nuevos()).tipoIncidenteId());
    }
    @Test void propiedadYRolDelTokenSeImponenEnServidor() throws Exception {
        var antes=guardado();
        error(403,"No tienes permiso para editar este incidente",()->incidentes.editar(incidenteId,nuevos(),otroCiudadano));
        for(var actor:List.of(operador,usuario("ADMINISTRADOR")))mvc.perform(put("/api/incidentes/"+incidenteId)
                .header("Authorization",bearer(actor)).contentType("application/json").content(cuerpo(nuevos())))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        assertEquals(antes,guardado());
    }
    @Test void cuentaYRolActualesInactivosCambiadosOInexistentesSon403() {
        var antes=guardado();
        jdbc.update("UPDATE public.usuarios SET estado='INACTIVO' WHERE id=?",ciudadano.id());
        error(403,"La cuenta no está activa o su rol cambió",()->editar(nuevos()));
        jdbc.update("UPDATE public.usuarios SET estado='ACTIVO',id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='OPERADOR') WHERE id=?",ciudadano.id());
        error(403,"La cuenta no está activa o su rol cambió",()->editar(nuevos()));
        error(403,"La cuenta no está activa o su rol cambió",()->incidentes.editar(incidenteId,nuevos(),new UsuarioToken(Integer.MAX_VALUE,"CIUDADANO")));
        jdbc.update("UPDATE public.usuarios SET id_rol=(SELECT id_rol FROM public.roles WHERE nombre_rol='CIUDADANO') WHERE id=?",ciudadano.id());
        new TransactionTemplate(transactionManager).execute(s->{
            jdbc.update("UPDATE public.roles SET estado='INACTIVO' WHERE nombre_rol='CIUDADANO'");
            error(403,"La cuenta no está activa o su rol cambió",()->editar(nuevos()));s.setRollbackOnly();return null;
        });
        assertEquals(antes,guardado());
    }
    @Test void enAtencionYFinalizadoBloqueanSinAlterarHistorial() {
        priorizar(incidenteId,"MEDIA");var a=asignaciones.crear(new CrearAsignacionDTO(incidenteId,unidad()),operador);
        var historial=repoAsignaciones.listarPorIncidente(incidenteId);var antes=guardado();
        error(409,"Solo se pueden editar incidentes PENDIENTE",()->editar(nuevos()));
        assertEquals(antes,guardado());assertEquals(historial,repoAsignaciones.listarPorIncidente(incidenteId));
        asignaciones.actualizarEstado(a.id(),new ActualizarEstadoAsignacionDTO("EN_ATENCION",null),operador);
        asignaciones.actualizarEstado(a.id(),new ActualizarEstadoAsignacionDTO("FINALIZADA",null),operador);
        incidentes.actualizarEstado(incidenteId,new ActualizarEstadoIncidenteDTO("FINALIZADO",null),operador);
        var cerrado=guardado();var finalizadas=repoAsignaciones.listarPorIncidente(incidenteId);
        error(409,"Solo se pueden editar incidentes PENDIENTE",()->editar(nuevos()));
        assertEquals(cerrado,guardado());assertEquals(finalizadas,repoAsignaciones.listarPorIncidente(incidenteId));
    }
    @Test void canceladoInclusoConDatosIdenticosNoSePuedeEditar() {
        incidentes.actualizarEstado(incidenteId,new ActualizarEstadoIncidenteDTO("CANCELADO","Motivo original"),operador);
        var antes=guardado();error(409,"Solo se pueden editar incidentes PENDIENTE",()->editar(datos(antes.descripcion(),"19.4326","-99.1332",tipoId)));
        assertEquals(antes,guardado());
    }
    @Test void dosEdicionesConcurrentesSonAtomicasYLaUltimaPrevalece() throws Exception {
        priorizar(incidenteId,"ALTA");var antes=guardado();
        var a=datos("EDICION A","10","20",tipoId);var b=datos("EDICION B","-30","-40",otroTipoId);
        var r=carrera(()->editar(a),200,()->editar(b),200);assertEquals(List.of(200,200),r.stream().map(Resultado::status).toList());
        var finalizado=guardado();assertTrue(r.stream().anyMatch(x->x.valor().equals(finalizado)));
        assertEquals("ALTA",finalizado.prioridad());assertEquals(antes.fechaHoraReporte(),finalizado.fechaHoraReporte());
        if(finalizado.descripcion().equals("EDICION A")){assertEquals(10,finalizado.latitud());assertEquals(20,finalizado.longitud());assertEquals(tipoId,finalizado.tipoIncidenteId());}
        else{assertEquals("EDICION B",finalizado.descripcion());assertEquals(-30,finalizado.latitud());assertEquals(-40,finalizado.longitud());assertEquals(otroTipoId,finalizado.tipoIncidenteId());}
    }
    @Test void prioridadConcurrenteNoSePierdeAlEditar() throws Exception {
        var antes=guardado();var r=carrera(()->editar(nuevos()),200,()->incidentes.actualizarPrioridad(incidenteId,new ActualizarPrioridadDTO("ALTA"),operador),200);
        assertEquals(List.of(200,200),r.stream().map(Resultado::status).toList());
        var despues=guardado();assertEquals("ALTA",despues.prioridad());assertEquals("EDITADO LOCAL",despues.descripcion());
        assertEquals(antes.fechaHoraReporte(),despues.fechaHoraReporte());assertEquals("PENDIENTE",despues.estado());
    }
    @Test void asignacionConcurrentePermiteEditarAntesORechazaDespuesSinReabrir() throws Exception {
        for(int intento=0;intento<4;intento++) {
            long i=incidente(),u=unidad();priorizar(i,"MEDIA");
            var r=carrera(()->incidentes.editar(i,nuevos(),ciudadano),200,()->asignaciones.crear(new CrearAsignacionDTO(i,u),operador),201);
            assertTrue(Set.of(200,409).contains(r.get(0).status()));assertEquals(201,r.get(1).status());
            var actual=repo.buscarPorId(i).orElseThrow();assertEquals("EN_ATENCION",actual.estado());assertEquals("MEDIA",actual.prioridad());
            assertEquals(r.get(0).status()==200?"EDITADO LOCAL":"REPORTE LOCAL ORIGINAL",actual.descripcion());
            assertEquals(1,repoAsignaciones.listarPorIncidente(i).size());assertTrue(repo.tieneAsignacionesActivas(i));
        }
    }
    @Test void iniciarAtencionConcurrenteSiempreBloqueaEdicionDelIncidenteYaAsignado() throws Exception {
        priorizar(incidenteId,"BAJA");var a=asignaciones.crear(new CrearAsignacionDTO(incidenteId,unidad()),operador);var antes=guardado();
        var r=carrera(()->editar(nuevos()),200,()->asignaciones.actualizarEstado(a.id(),new ActualizarEstadoAsignacionDTO("EN_ATENCION",null),operador),200);
        assertEquals(List.of(409,200),r.stream().map(Resultado::status).toList());assertEquals(antes,guardado());
        assertEquals("EN_ATENCION",repoAsignaciones.buscarPorId(a.id()).orElseThrow().estado());
    }
    @Test void cancelacionConcurrenteNuncaEsReabiertaPorEdicion() throws Exception {
        var r=carrera(()->editar(nuevos()),200,()->incidentes.actualizarEstado(incidenteId,new ActualizarEstadoIncidenteDTO("CANCELADO","Cierre concurrente"),operador),200);
        assertTrue(Set.of(200,409).contains(r.get(0).status()));assertEquals(200,r.get(1).status());
        var actual=guardado();assertEquals("CANCELADO",actual.estado());assertEquals("Cierre concurrente",actual.motivoCancelacion());
        assertEquals(r.get(0).status()==200?"EDITADO LOCAL":"REPORTE LOCAL ORIGINAL",actual.descripcion());
    }
    @Test void precisionYLimitesSeGuardanComoEnCreacion() {
        var redondeado=editar(datos("Precisión","20.1234567","-100.6543217",tipoId));
        assertEquals(20.123457,redondeado.latitud());assertEquals(-100.654322,redondeado.longitud());
        var limite=editar(datos("Límites","90","-180",tipoId));assertEquals(90,limite.latitud());assertEquals(-180,limite.longitud());
    }
}
