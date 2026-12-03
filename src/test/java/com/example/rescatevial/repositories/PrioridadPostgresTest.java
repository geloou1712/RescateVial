package com.example.rescatevial.repositories;

import com.example.rescatevial.models.Usuario;
import com.example.rescatevial.services.JwtService;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.sql.init.mode=never")
@EnabledIfEnvironmentVariable(named="RV_DB_TESTS",matches="true")
@Transactional
class PrioridadPostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired UsuarioRepository usuarios;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    MockMvc mvc;
    Usuario operador;
    Long incidenteId;
    Map<String,Long> temporales = new LinkedHashMap<>();
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        Usuario ciudadano=usuarios.buscarPorCorreo(System.getenv("TEST_CIUDADANO_EMAIL")).orElseThrow();
        operador=usuarios.buscarPorCorreo(System.getenv("TEST_OPERADOR_EMAIL")).orElseThrow();
        assertEquals("OPERADOR",operador.rol());
        Long tipo=jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre,descripcion) VALUES (?,?) RETURNING id",Long.class,
                "PRUEBA-PRIORIDAD-"+UUID.randomUUID(),"Tipo temporal rollback");
        temporales.put("tipos_incidente",tipo);
        incidenteId=jdbc.queryForObject("INSERT INTO public.incidentes (usuario_id,tipo_incidente_id,descripcion,latitud,longitud) VALUES (?,?,?,0,0) RETURNING id",
                Long.class,ciudadano.id(),tipo,"PRUEBA PRIORIDAD ROLLBACK");
        temporales.put("incidentes",incidenteId);
    }
    @AfterTransaction void confirmarRollback() {
        // Los nombres de tabla son constantes del código de prueba; los IDs siempre son parámetros.
        for(var fila:temporales.entrySet()) assertEquals(0,jdbc.queryForObject(
                "SELECT COUNT(*) FROM public."+fila.getKey()+" WHERE id = ?",Integer.class,fila.getValue()));
    }
    void priorizar(String prioridad,String estado) throws Exception {
        var antes=new IncidenteRepository(jdbc).buscarPorId(incidenteId).orElseThrow();
        mvc.perform(put("/api/incidentes/"+incidenteId+"/prioridad").header("Authorization","Bearer "+jwt.crearToken(operador))
                .contentType("application/json").content("{\"prioridad\":\""+prioridad+"\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.prioridad").value(prioridad)).andExpect(jsonPath("$.estado").value(estado));
        var guardado=new IncidenteRepository(jdbc).buscarPorId(incidenteId).orElseThrow();
        assertEquals(prioridad,guardado.prioridad());
        assertEquals(antes.fechaHoraReporte(),guardado.fechaHoraReporte());
        assertEquals(antes.descripcion(),guardado.descripcion());
        assertEquals(antes.usuarioId(),guardado.usuarioId());
        assertEquals(antes.tipoIncidenteId(),guardado.tipoIncidenteId());
        assertEquals(antes.latitud(),guardado.latitud());
        assertEquals(antes.longitud(),guardado.longitud());
    }
    @Test void persisteEnPendienteYAtencionYRechazaFinalizado() throws Exception {
        for(String prioridad:List.of("BAJA","MEDIA","ALTA","ALTA")) priorizar(prioridad,"PENDIENTE");
        Long servicio=jdbc.queryForObject("INSERT INTO public.servicios_apoyo (nombre,descripcion,telefono) VALUES (?,?,?) RETURNING id",
                Long.class,"Prueba prioridad","Servicio temporal rollback","000");
        temporales.put("servicios_apoyo",servicio);
        Long tipoUnidad=jdbc.queryForObject("INSERT INTO public.tipos_unidad (nombre) VALUES (?) RETURNING id",Long.class,"PRUEBA-"+UUID.randomUUID());
        temporales.put("tipos_unidad",tipoUnidad);
        Long unidad=jdbc.queryForObject("INSERT INTO public.unidades (nombre,codigo_unidad,tipo_unidad_id,servicio_apoyo_id) VALUES (?,?,?,?) RETURNING id",
                Long.class,"Unidad temporal rollback",UUID.randomUUID().toString().substring(0,25),tipoUnidad,servicio);
        temporales.put("unidades",unidad);
        Long asignacion=jdbc.queryForObject("INSERT INTO public.asignaciones (incidente_id,unidad_id,operador_id) VALUES (?,?,?) RETURNING id",
                Long.class,incidenteId,unidad,operador.id());
        temporales.put("asignaciones",asignacion);
        priorizar("MEDIA","EN_ATENCION");
        jdbc.update("UPDATE public.asignaciones SET estado = 'EN_ATENCION' WHERE id = ?",asignacion);
        jdbc.update("UPDATE public.asignaciones SET estado = 'FINALIZADA' WHERE id = ?",asignacion);
        jdbc.update("UPDATE public.incidentes SET estado = 'FINALIZADO' WHERE id = ?",incidenteId);
        rechazaCerrado();
    }
    @Test void rechazaCanceladoSinCambiarPrioridad() throws Exception {
        priorizar("MEDIA","PENDIENTE");
        jdbc.update("UPDATE public.incidentes SET estado = 'CANCELADO', motivo_cancelacion = ? WHERE id = ?","Cancelación temporal de prueba",incidenteId);
        rechazaCerrado();
    }
    void rechazaCerrado() throws Exception {
        mvc.perform(put("/api/incidentes/"+incidenteId+"/prioridad").header("Authorization","Bearer "+jwt.crearToken(operador))
                .contentType("application/json").content("{\"prioridad\":\"ALTA\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION"));
        assertEquals("MEDIA",jdbc.queryForObject("SELECT prioridad FROM public.incidentes WHERE id = ?",String.class,incidenteId));
    }
}
