package com.example.rescatevial.repositories;

import com.example.rescatevial.models.*;
import com.example.rescatevial.services.JwtService;
import java.sql.SQLException;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.sql.init.mode=never")
@EnabledIfEnvironmentVariable(named="RV_DB_TESTS",matches="true")
@Transactional
class AsignacionesPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired UsuarioRepository usuarios;
    @Autowired IncidenteRepository incidentes;
    @Autowired AsignacionRepository asignaciones;
    @Autowired UnidadDisponibilidadRepository unidades;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    MockMvc mvc;
    Usuario operador, ciudadano;
    long incidenteId, otraPersonaId, tipoId, servicioId, tipoUnidadId, unidadA, unidadB, fueraDeServicio;
    Map<String,List<Long>> temporales=new LinkedHashMap<>();
    long recordar(String tabla, Long id) {
        assertNotNull(id); temporales.computeIfAbsent(tabla,k->new ArrayList<>()).add(id); return id;
    }
    long nuevoIncidente(long usuarioId, boolean prioridad) {
        long id=recordar("incidentes",jdbc.queryForObject("INSERT INTO public.incidentes (usuario_id,tipo_incidente_id,descripcion,latitud,longitud) VALUES (?,?,?,0,0) RETURNING id",
                Long.class,usuarioId,tipoId,"PRUEBA ASIGNACIONES ROLLBACK"));
        if(prioridad) jdbc.update("UPDATE public.incidentes SET prioridad='ALTA' WHERE id=?",id);
        return id;
    }
    long nuevaUnidad(String estado) {
        return recordar("unidades",jdbc.queryForObject("INSERT INTO public.unidades (nombre,codigo_unidad,tipo_unidad_id,servicio_apoyo_id,estado) VALUES (?,?,?,?,?) RETURNING id",
                Long.class,"Unidad temporal rollback",UUID.randomUUID().toString().substring(0,25),tipoUnidadId,servicioId,estado));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        ciudadano=usuarios.buscarPorCorreo(System.getenv("TEST_CIUDADANO_EMAIL")).orElseThrow();
        operador=usuarios.buscarPorCorreo(System.getenv("TEST_OPERADOR_EMAIL")).orElseThrow();
        tipoId=recordar("tipos_incidente",jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "PRUEBA-ASIGNACIONES-"+UUID.randomUUID(),"Tipo temporal rollback"));
        servicioId=recordar("servicios_apoyo",jdbc.queryForObject("INSERT INTO public.servicios_apoyo (nombre,descripcion,telefono) VALUES (?,?,?) RETURNING id",Long.class,
                "Servicio temporal","Prueba rollback","000"));
        tipoUnidadId=recordar("tipos_unidad",jdbc.queryForObject("INSERT INTO public.tipos_unidad (nombre) VALUES (?) RETURNING id",Long.class,"PRUEBA-"+UUID.randomUUID()));
        otraPersonaId=recordar("usuarios",jdbc.queryForObject("INSERT INTO public.usuarios (nombre,correo,contrasena_hash,id_rol) VALUES (?,?,?,(SELECT id_rol FROM public.roles WHERE nombre_rol='CIUDADANO')) RETURNING id",
                Long.class,"Cuenta temporal",UUID.randomUUID()+"@example.invalid","sin-login"));
        incidenteId=nuevoIncidente(ciudadano.id(),true);
        unidadA=nuevaUnidad("OPERATIVA");unidadB=nuevaUnidad("OPERATIVA");fueraDeServicio=nuevaUnidad("FUERA_DE_SERVICIO");
        jdbc.update("UPDATE public.unidades SET latitud=19.4326, longitud=-99.1332 WHERE id=?",unidadB);
    }
    @AfterTransaction void comprobarRollback() {
        for(var grupo:temporales.entrySet()) for(long id:grupo.getValue()) assertEquals(0,
                jdbc.queryForObject("SELECT COUNT(*) FROM public."+grupo.getKey()+" WHERE id=?",Integer.class,id));
    }
    String token(Usuario usuario) { return "Bearer "+jwt.crearToken(usuario); }
    String otroCiudadano() { return token(new Usuario(Math.toIntExact(otraPersonaId),"Prueba","test@example.invalid","sin-login","ACTIVO","CIUDADANO")); }
    ResultActions crear(long incidente,long unidad) throws Exception {
        return mvc.perform(post("/api/asignaciones").header("Authorization",token(operador)).contentType("application/json")
                .content("{\"incidenteId\":"+incidente+",\"unidadId\":"+unidad+",\"operadorId\":999,\"estado\":\"FINALIZADA\",\"fechaHoraAsignacion\":\"2000-01-01T00:00:00Z\"}"));
    }
    long crearYLeer(long incidente,long unidad) throws Exception {
        var result=crear(incidente,unidad).andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("ASIGNADA"))
                .andExpect(jsonPath("$.operadorId").value(operador.id())).andExpect(jsonPath("$.unidadId").value(unidad)).andReturn();
        String location=result.getResponse().getHeader("Location");assertNotNull(location);
        long id=recordar("asignaciones",Long.parseLong(location.substring(location.lastIndexOf('/')+1)));
        var guardada=new AsignacionRepository(jdbc).buscarPorId(id).orElseThrow();
        assertEquals((long)operador.id(),guardada.operadorId());assertNotNull(guardada.fechaHoraAsignacion());
        assertNotEquals(2000,guardada.fechaHoraAsignacion().getYear());assertNull(guardada.motivoCancelacion());
        return id;
    }
    @Test void variasUnidadesPersistenYActualizanDisponibilidadYEstadoConPermisos() throws Exception {
        assertTrue(unidades.listarDisponibles().stream().anyMatch(u->u.id()==unidadA));
        var conCoordenadas=unidades.listarDisponibles().stream().filter(u->u.id()==unidadB).findFirst().orElseThrow();
        assertEquals(19.4326,conCoordenadas.latitud());assertEquals(-99.1332,conCoordenadas.longitud());
        assertFalse(unidades.listarDisponibles().stream().anyMatch(u->u.id()==fueraDeServicio));
        long a=crearYLeer(incidenteId,unidadA);crearYLeer(incidenteId,unidadB);
        assertEquals("EN_ATENCION",incidentes.buscarPorId(incidenteId).orElseThrow().estado());
        assertFalse(incidentes.listarPendientes().stream().anyMatch(i->i.id()==incidenteId));
        assertEquals(2,asignaciones.listarPorIncidente(incidenteId).size());
        assertFalse(unidades.listarDisponibles().stream().anyMatch(u->u.id()==unidadA||u.id()==unidadB));
        mvc.perform(get("/api/asignaciones").param("incidenteId",String.valueOf(incidenteId)).header("Authorization",token(ciudadano)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/asignaciones/"+a).header("Authorization",otroCiudadano())).andExpect(status().isForbidden());
        mvc.perform(get("/api/asignaciones").param("incidenteId",String.valueOf(incidenteId)).header("Authorization",otroCiudadano())).andExpect(status().isForbidden());
        mvc.perform(get("/api/asignaciones").header("Authorization",otroCiudadano())).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/unidades/disponibles").header("Authorization",token(operador))).andExpect(status().isOk());
    }
    @Test void erroresNoDeshacenExitosDeOtrasPeticionesNiOcupanUnidad() throws Exception {
        long sinPrioridad=nuevoIncidente(ciudadano.id(),false);
        crear(sinPrioridad,unidadA).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("El incidente debe tener prioridad antes de asignar unidades"));
        long cancelado=nuevoIncidente(ciudadano.id(),true);
        jdbc.update("UPDATE public.incidentes SET estado='CANCELADO',motivo_cancelacion='Prueba rollback' WHERE id=?",cancelado);
        crear(cancelado,unidadA).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("No se pueden asignar unidades a un incidente cerrado"));
        crear(incidenteId,fueraDeServicio).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La unidad está fuera de servicio"));
        crear(incidenteId,Long.MAX_VALUE).andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("La unidad no existe"));
        long a=crearYLeer(incidenteId,unidadA);
        long otro=nuevoIncidente(ciudadano.id(),true);
        crear(otro,unidadA).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La unidad ya tiene una asignación activa"));
        assertTrue(asignaciones.buscarPorId(a).isPresent());
        jdbc.update("UPDATE public.asignaciones SET estado='EN_ATENCION' WHERE id=?",a);
        crear(otro,unidadA).andExpect(status().isConflict());
        crearYLeer(incidenteId,unidadB);
        assertEquals(2,asignaciones.listarPorIncidente(incidenteId).size());
        assertEquals("PENDIENTE",incidentes.buscarPorId(otro).orElseThrow().estado());
    }
    @Test void indiceParcialImpideDuplicadosInclusoFueraDelServicio() throws Exception {
        crearYLeer(incidenteId,unidadA);
        var c=DataSourceUtils.getConnection(dataSource);var savepoint=c.setSavepoint();
        try(var s=c.prepareStatement("INSERT INTO public.asignaciones (incidente_id,unidad_id,operador_id) VALUES (?,?,?)")) {
            s.setLong(1,incidenteId);s.setLong(2,unidadA);s.setLong(3,operador.id());
            SQLException error=assertThrows(SQLException.class,s::executeUpdate);
            assertEquals("23505",error.getSQLState());assertTrue(error.getMessage().contains("uq_unidad_asignacion_activa"));
        } finally { c.rollback(savepoint);c.releaseSavepoint(savepoint); }
        assertEquals(1,asignaciones.listarPorIncidente(incidenteId).size());
    }
    @Test void historialCerradoSeConservaYLiberaUnidad() throws Exception {
        long a=crearYLeer(incidenteId,unidadA);
        jdbc.update("UPDATE public.asignaciones SET estado='CANCELADA',motivo_cancelacion='Prueba rollback' WHERE id=?",a);
        assertTrue(unidades.listarDisponibles().stream().anyMatch(u->u.id()==unidadA));
        long b=crearYLeer(incidenteId,unidadA);
        jdbc.update("UPDATE public.asignaciones SET estado='EN_ATENCION' WHERE id=?",b);
        jdbc.update("UPDATE public.asignaciones SET estado='FINALIZADA' WHERE id=?",b);
        assertTrue(unidades.listarDisponibles().stream().anyMatch(u->u.id()==unidadA));
        var historial=asignaciones.listarPorIncidente(incidenteId);
        assertEquals(2,historial.size());assertEquals("CANCELADA",historial.get(0).estado());assertEquals("FINALIZADA",historial.get(1).estado());
        jdbc.update("UPDATE public.incidentes SET estado='FINALIZADO' WHERE id=?",incidenteId);
        crear(incidenteId,unidadA).andExpect(status().isConflict());
    }
}
