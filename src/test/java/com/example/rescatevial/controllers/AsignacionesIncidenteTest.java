package com.example.rescatevial.controllers;

import com.example.rescatevial.models.*;
import com.example.rescatevial.repositories.*;
import com.example.rescatevial.services.JwtService;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration", "jwt.secreto=secreto-exclusivo-pruebas-asignaciones", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class AsignacionesIncidenteTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean AsignacionRepository asignaciones;
    @MockitoBean IncidenteRepository incidentes;
    @MockitoBean UnidadDisponibilidadRepository unidades;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    static final String BODY="{\"incidenteId\":4,\"unidadId\":11}";
    Incidente incidente(String estado, String prioridad, long usuarioId) {
        return new Incidente(4L,"Prueba",0,0,prioridad,estado,usuarioId,3L,OffsetDateTime.parse("2026-12-02T18:00:00Z"),null);
    }
    Asignacion asignacion(long unidadId) {
        return new Asignacion(25L,4L,unidadId,OffsetDateTime.parse("2026-12-02T18:01:00Z"),"ASIGNADA",8L,null);
    }
    String token(String rol) { return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO",rol)); }
    ResultActions crear(String body,String rol) throws Exception {
        return mvc.perform(post("/api/asignaciones").header("Authorization",token(rol)).contentType("application/json").content(body));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(asignaciones.cuentaActivaConRol(anyLong(),anyString())).thenReturn(true);
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA",8)));
        when(incidentes.buscarPorId(4)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA",8)));
        when(unidades.bloquearUnidad(11)).thenReturn(Optional.of(new Unidad(11L,"Ambulancia","OPERATIVA",null,null,2L)));
        when(asignaciones.crear(4,11,8)).thenReturn(asignacion(11));
    }
    @Test void creaUnaUnidadConOperadorDelTokenYLocation() throws Exception {
        crear(BODY,"OPERADOR").andExpect(status().isCreated()).andExpect(header().string("Location","/api/asignaciones/25"))
                .andExpect(jsonPath("$.id").value(25)).andExpect(jsonPath("$.incidenteId").value(4))
                .andExpect(jsonPath("$.unidadId").value(11)).andExpect(jsonPath("$.operadorId").value(8))
                .andExpect(jsonPath("$.estado").value("ASIGNADA")).andExpect(jsonPath("$.fechaHoraAsignacion").exists())
                .andExpect(jsonPath("$.motivoCancelacion").isEmpty());
        var orden=inOrder(incidentes,unidades,asignaciones);
        orden.verify(asignaciones).cuentaActivaConRol(8,"OPERADOR");
        orden.verify(incidentes).buscarPorIdParaActualizar(4);
        orden.verify(unidades).bloquearUnidad(11);
        orden.verify(asignaciones).unidadOcupada(11);
        orden.verify(asignaciones).crear(4,11,8);
    }
    @Test void ignoraIdentidadFechaYEstadoDelCliente() throws Exception {
        crear(BODY.replace("}",",\"operadorId\":999,\"estado\":\"FINALIZADA\",\"fechaHoraAsignacion\":\"2000-01-01T00:00:00Z\"}"),"OPERADOR")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.operadorId").value(8)).andExpect(jsonPath("$.estado").value("ASIGNADA"));
        verify(asignaciones).crear(4,11,8);
    }
    @Test void exigeIdsValidosYCuerpoIndividual() throws Exception {
        for(String body:List.of("{}","{\"incidenteId\":4}","{\"incidenteId\":null,\"unidadId\":11}",
                BODY.replace(":4",":0"),BODY.replace(":11",":-1"),"[]","{")) {
            crear(body,"OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        }
        verifyNoInteractions(asignaciones,incidentes,unidades);
    }
    @Test void prohibeCrearACiudadanoYAdminYExigeJWT() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) crear(BODY,rol).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        mvc.perform(post("/api/asignaciones").contentType("application/json").content(BODY)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(post("/api/asignaciones").header("Authorization","Bearer invalido").contentType("application/json").content(BODY))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isNotEmpty());
        verifyNoInteractions(asignaciones,incidentes,unidades);
    }
    @Test void revalidaEstadoYRolActualesDeCuenta() throws Exception {
        when(asignaciones.cuentaActivaConRol(8,"OPERADOR")).thenReturn(false);
        crear(BODY,"OPERADOR").andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        verifyNoInteractions(incidentes,unidades);
    }
    @Test void incidenteCerradoOPrioridadAusenteImpidenCrear() throws Exception {
        for(String estado:List.of("FINALIZADO","CANCELADO")) {
            when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente(estado,"ALTA",8)));
            crear(BODY,"OPERADOR").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("No se pueden asignar unidades a un incidente cerrado"));
        }
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente("PENDIENTE",null,8)));
        crear(BODY,"OPERADOR").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("El incidente debe tener prioridad antes de asignar unidades"));
        verifyNoInteractions(unidades);
        verify(asignaciones,never()).crear(anyLong(),anyLong(),anyLong());
    }
    @Test void aceptaIncidenteEnAtencionParaAgregarOtraUnidad() throws Exception {
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente("EN_ATENCION","MEDIA",8)));
        crear(BODY,"OPERADOR").andExpect(status().isCreated());
    }
    @Test void referenciasInexistentesDevuelven404() throws Exception {
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.empty());
        crear(BODY,"OPERADOR").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("El incidente no existe"));
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA",8)));
        when(unidades.bloquearUnidad(11)).thenReturn(Optional.empty());
        crear(BODY,"OPERADOR").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("La unidad no existe"));
        verify(asignaciones,never()).crear(anyLong(),anyLong(),anyLong());
    }
    @Test void unidadFueraDeServicioUOcupadaDevuelve409() throws Exception {
        when(unidades.bloquearUnidad(11)).thenReturn(Optional.of(new Unidad(11L,"Prueba","FUERA_DE_SERVICIO",null,null,2L)));
        crear(BODY,"OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La unidad está fuera de servicio"));
        when(unidades.bloquearUnidad(11)).thenReturn(Optional.of(new Unidad(11L,"Prueba","OPERATIVA",null,null,2L)));
        when(asignaciones.unidadOcupada(11)).thenReturn(true);
        crear(BODY,"OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La unidad ya tiene una asignación activa"));
        verify(asignaciones,never()).crear(anyLong(),anyLong(),anyLong());
    }
    @Test void indiceUnicoEsUltimaDefensaConErrorSeguro() throws Exception {
        when(asignaciones.crear(4,11,8)).thenThrow(new DuplicateKeyException("conflicto",
                new SQLException("duplicate key violates unique constraint uq_unidad_asignacion_activa","23505")));
        crear(BODY,"OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La unidad ya tiene una asignación activa"));
    }
    @Test void listaPorIncidenteConPropiedadYVacioValido() throws Exception {
        when(asignaciones.listarPorIncidente(4)).thenReturn(List.of(asignacion(11)));
        for(String rol:List.of("OPERADOR","ADMINISTRADOR","CIUDADANO")) mvc.perform(get("/api/asignaciones").param("incidenteId","4").header("Authorization",token(rol)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].incidenteId").value(4));
        when(asignaciones.listarPorIncidente(4)).thenReturn(List.of());
        mvc.perform(get("/api/asignaciones").param("incidenteId","4").header("Authorization",token("OPERADOR")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        when(incidentes.buscarPorId(4)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA",99)));
        mvc.perform(get("/api/asignaciones").param("incidenteId","4").header("Authorization",token("CIUDADANO")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para consultar las asignaciones de este incidente"));
    }
    @Test void listaSinFiltroNoExponeAsignacionesAjenasAlCiudadano() throws Exception {
        when(asignaciones.listarPropias(8)).thenReturn(List.of(asignacion(11)));
        mvc.perform(get("/api/asignaciones").header("Authorization",token("CIUDADANO"))).andExpect(status().isOk());
        verify(asignaciones).listarPropias(8); verify(asignaciones,never()).listar();
        mvc.perform(get("/api/asignaciones").header("Authorization",token("OPERADOR"))).andExpect(status().isOk());
        verify(asignaciones).listar();
    }
    @Test void detalleRevalidaPropiedadYDevuelve404() throws Exception {
        when(asignaciones.buscarPorId(25)).thenReturn(Optional.of(asignacion(11)));
        mvc.perform(get("/api/asignaciones/25").header("Authorization",token("CIUDADANO"))).andExpect(status().isOk());
        when(incidentes.buscarPorId(4)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA",99)));
        mvc.perform(get("/api/asignaciones/25").header("Authorization",token("CIUDADANO"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/asignaciones/999").header("Authorization",token("OPERADOR")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("La asignación no existe"));
    }
    @Test void filtroValidaIdYExistencia() throws Exception {
        mvc.perform(get("/api/asignaciones").param("incidenteId","0").header("Authorization",token("OPERADOR")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El ID del incidente debe ser positivo"));
        mvc.perform(get("/api/asignaciones").param("incidenteId","abc").header("Authorization",token("OPERADOR"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/asignaciones").param("incidenteId","999").header("Authorization",token("OPERADOR")))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("El incidente no existe"));
    }
    @Test void disponiblesUsaContratoUnidadYPermisos() throws Exception {
        when(unidades.listarDisponibles()).thenReturn(List.of(new Unidad(11L,"Ambulancia","OPERATIVA",null,null,2L)));
        for(String rol:List.of("OPERADOR","ADMINISTRADOR")) mvc.perform(get("/api/unidades/disponibles").header("Authorization",token(rol)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(11))
                .andExpect(jsonPath("$[0].estado").value("OPERATIVA")).andExpect(jsonPath("$[0].latitud").isEmpty());
        mvc.perform(get("/api/unidades/disponibles").header("Authorization",token("CIUDADANO"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/unidades/disponibles")).andExpect(status().isUnauthorized());
    }
    @Test void lecturasRevalidanCuentaActiva() throws Exception {
        when(asignaciones.cuentaActivaConRol(anyLong(),anyString())).thenReturn(false);
        mvc.perform(get("/api/unidades/disponibles").header("Authorization",token("OPERADOR"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/asignaciones").header("Authorization",token("OPERADOR"))).andExpect(status().isForbidden());
        verifyNoInteractions(unidades);
    }
    @Test void disponibilidadVaciaYFallosDeBaseTienenRespuestaUtil() throws Exception {
        mvc.perform(get("/api/unidades/disponibles").header("Authorization",token("OPERADOR")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        when(asignaciones.cuentaActivaConRol(anyLong(),anyString())).thenThrow(new DataAccessResourceFailureException("detalle interno"));
        crear(BODY,"OPERADOR").andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.message").isNotEmpty());
    }
    @Test void resultadosPorUnidadSonIndependientes() throws Exception {
        crear(BODY,"OPERADOR").andExpect(status().isCreated());
        when(asignaciones.unidadOcupada(11)).thenReturn(true);
        crear(BODY,"OPERADOR").andExpect(status().isConflict());
        verify(asignaciones,times(1)).crear(4,11,8);
    }
    @Test void preflightPostYGetPermitenFrontend() throws Exception {
        for(String[] ruta:List.of(new String[]{"/api/asignaciones","POST"},new String[]{"/api/unidades/disponibles","GET"})) {
            mvc.perform(options(ruta[0]).header("Origin","https://rescatevialfr.vercel.app")
                    .header("Access-Control-Request-Method",ruta[1]).header("Access-Control-Request-Headers","authorization,content-type"))
                    .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://rescatevialfr.vercel.app"));
        }
    }
}
