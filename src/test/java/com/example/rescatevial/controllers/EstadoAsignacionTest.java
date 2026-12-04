package com.example.rescatevial.controllers;

import com.example.rescatevial.models.*;
import com.example.rescatevial.repositories.*;
import com.example.rescatevial.services.JwtService;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration", "jwt.secreto=secreto-exclusivo-pruebas-estados", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class EstadoAsignacionTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean AsignacionRepository asignaciones;
    @MockitoBean IncidenteRepository incidentes;
    @MockitoBean UnidadDisponibilidadRepository unidades;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    Asignacion asignacion(String estado,String motivo) {
        return new Asignacion(25L,4L,11L,OffsetDateTime.parse("2026-12-02T18:01:00Z"),estado,7L,motivo);
    }
    Incidente incidente(String estado) {
        return new Incidente(4L,"Prueba",0,0,"ALTA",estado,9L,3L,OffsetDateTime.parse("2026-12-02T18:00:00Z"),null);
    }
    String token(String rol) { return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO",rol)); }
    ResultActions enviar(String id,String body,String rol) throws Exception {
        return mvc.perform(put("/api/asignaciones/"+id+"/estado").header("Authorization",token(rol)).contentType("application/json").content(body));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(asignaciones.cuentaActivaConRol(8,"OPERADOR")).thenReturn(true);
        when(asignaciones.buscarPorId(25)).thenReturn(Optional.of(asignacion("ASIGNADA",null)));
        when(asignaciones.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(asignacion("ASIGNADA",null)));
        when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente("EN_ATENCION")));
        when(unidades.bloquearUnidad(11)).thenReturn(Optional.of(new Unidad(11L,"Prueba","OPERATIVA",null,null,2L)));
    }
    @Test void admiteTodasLasTransicionesPermitidasYConservaIdentidad() throws Exception {
        for(String origen:List.of("ASIGNADA","EN_ATENCION")) {
            when(asignaciones.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(asignacion(origen,null)));
            List<String> destinos="ASIGNADA".equals(origen)?List.of("EN_ATENCION","CANCELADA"):List.of("FINALIZADA","CANCELADA");
            for(String destino:destinos) {
                String motivo="CANCELADA".equals(destino)?"Cambio operativo":null;
                when(asignaciones.actualizarEstado(25,destino,motivo)).thenReturn(asignacion(destino,motivo));
                String body="{\"estado\":\""+destino+"\""+(motivo==null?"":",\"motivoCancelacion\":\"  Cambio operativo  \"")+",\"operadorId\":999,\"unidadId\":999}";
                enviar("25",body,"OPERADOR").andExpect(status().isOk()).andExpect(jsonPath("$.estado").value(destino))
                        .andExpect(jsonPath("$.id").value(25)).andExpect(jsonPath("$.unidadId").value(11))
                        .andExpect(jsonPath("$.operadorId").value(7)).andExpect(jsonPath("$.incidenteId").value(4))
                        .andExpect(jsonPath("$.fechaHoraAsignacion").exists());
            }
        }
        verify(incidentes,never()).actualizarPrioridad(anyLong(),anyString());
    }
    @Test void tomaBloqueosEnOrdenCompatibleConCreacion() throws Exception {
        when(asignaciones.actualizarEstado(25,"EN_ATENCION",null)).thenReturn(asignacion("EN_ATENCION",null));
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isOk());
        var orden=inOrder(asignaciones,incidentes,unidades);
        orden.verify(asignaciones).cuentaActivaConRol(8,"OPERADOR");
        orden.verify(asignaciones).buscarPorId(25);
        orden.verify(incidentes).buscarPorIdParaActualizar(4);
        orden.verify(unidades).bloquearUnidad(11);
        orden.verify(asignaciones).buscarPorIdParaActualizar(25);
        orden.verify(asignaciones).actualizarEstado(25,"EN_ATENCION",null);
    }
    @Test void cancelacionRequiereMotivoYNoSeAceptaEnOtrasAcciones() throws Exception {
        for(String body:List.of("{\"estado\":\"CANCELADA\"}","{\"estado\":\"CANCELADA\",\"motivoCancelacion\":null}",
                "{\"estado\":\"CANCELADA\",\"motivoCancelacion\":\"  \"}")) {
            enviar("25",body,"OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El motivo de cancelación es obligatorio"));
        }
        enviar("25","{\"estado\":\"EN_ATENCION\",\"motivoCancelacion\":\"motivo\"}","OPERADOR")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El motivo de cancelación solo se permite al cancelar"));
        verify(asignaciones,never()).actualizarEstado(anyLong(),anyString(),any());
    }
    @Test void validaEstadoIdsYCuerpo() throws Exception {
        for(String body:List.of("{}","{\"estado\":null}","{\"estado\":\"ASIGNADA\"}","{\"estado\":\"en_atencion\"}","{\"estado\":\" ALTA \"}")) {
            enviar("25",body,"OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El estado debe ser EN_ATENCION, FINALIZADA o CANCELADA"));
        }
        enviar("25","{","OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        enviar("0","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El ID de la asignación debe ser positivo"));
        enviar("abc","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
    }
    @Test void noPermiteSaltoAFinalizadaNiRepetirEstadoActivo() throws Exception {
        enviar("25","{\"estado\":\"FINALIZADA\"}","OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Transición de asignación no permitida"));
        when(asignaciones.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(asignacion("EN_ATENCION",null)));
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Transición de asignación no permitida"));
        verify(asignaciones,never()).actualizarEstado(anyLong(),anyString(),any());
    }
    @Test void cerradasSonInmutablesInclusoSiSeRepiteEstado() throws Exception {
        for(String estado:List.of("FINALIZADA","CANCELADA")) {
            when(asignaciones.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(asignacion(estado,null)));
            enviar("25","{\"estado\":\"CANCELADA\",\"motivoCancelacion\":\"Prueba\"}","OPERADOR")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("La asignación ya está cerrada"));
        }
    }
    @Test void incidenteCerradoNoSeReabre() throws Exception {
        for(String estado:List.of("FINALIZADO","CANCELADO")) {
            when(incidentes.buscarPorIdParaActualizar(4)).thenReturn(Optional.of(incidente(estado)));
            enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("No se puede cambiar una asignación de un incidente cerrado"));
        }
        verify(asignaciones,never()).actualizarEstado(anyLong(),anyString(),any());
    }
    @Test void revalidaEstadoDespuesDeEsperarBloqueo() throws Exception {
        when(asignaciones.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(asignacion("CANCELADA","Otro operador")));
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isConflict());
        verify(asignaciones,never()).actualizarEstado(anyLong(),anyString(),any());
    }
    @Test void soloOperadorConCuentaYRolActualActivos() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) enviar("25","{\"estado\":\"EN_ATENCION\"}",rol)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        when(asignaciones.cuentaActivaConRol(8,"OPERADOR")).thenReturn(false);
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        verify(asignaciones,never()).actualizarEstado(anyLong(),anyString(),any());
    }
    @Test void tokenFaltanteOInvalidoProduce401() throws Exception {
        mvc.perform(put("/api/asignaciones/25/estado").contentType("application/json").content("{\"estado\":\"EN_ATENCION\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(put("/api/asignaciones/25/estado").header("Authorization","Bearer invalido").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isNotEmpty());
    }
    @Test void asignacionInexistenteDevuelve404() throws Exception {
        when(asignaciones.buscarPorId(25)).thenReturn(Optional.empty());
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("La asignación no existe"));
    }
    @Test void baseNoDisponibleDevuelveMessageSeguro() throws Exception {
        when(asignaciones.cuentaActivaConRol(8,"OPERADOR")).thenThrow(new DataAccessResourceFailureException("detalle SQL"));
        enviar("25","{\"estado\":\"EN_ATENCION\"}","OPERADOR").andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.message").isNotEmpty());
    }
    @Test void preflightPutDesdeVercel() throws Exception {
        mvc.perform(options("/api/asignaciones/25/estado").header("Origin","https://rescatevialfr.vercel.app")
                .header("Access-Control-Request-Method","PUT").header("Access-Control-Request-Headers","authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://rescatevialfr.vercel.app"));
    }
}
