package com.example.rescatevial.controllers;

import com.example.rescatevial.models.Incidente;
import com.example.rescatevial.models.Usuario;
import com.example.rescatevial.repositories.IncidenteRepository;
import com.example.rescatevial.services.JwtService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "jwt.secreto=secreto-ficticio-cierre-local", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class CierreIncidenteTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean IncidenteRepository repo;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;

    Incidente incidente(String estado, String motivo) {
        return new Incidente(25L,"Obstáculo en la vía",19.4326,-99.1332,"MEDIA",estado,7L,5L,
                OffsetDateTime.parse("2026-12-03T16:00:00Z"),motivo);
    }
    String token(String rol) {
        return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","test@example.invalid","sin-login","ACTIVO",rol));
    }
    ResultActions enviar(String id, String body, String rol) throws Exception {
        return mvc.perform(put("/api/incidentes/"+id+"/estado").header("Authorization",token(rol))
                .contentType("application/json").content(body));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(repo.operadorActivo(8)).thenReturn(true);
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente("EN_ATENCION",null)));
        when(repo.tieneAsignacionFinalizada(25)).thenReturn(true);
    }
    @Test void finalizaYDevuelveElIncidenteCompletoSinCambiarIdentidad() throws Exception {
        when(repo.actualizarEstado(25,"FINALIZADO",null)).thenReturn(incidente("FINALIZADO",null));
        enviar("25","{\"estado\":\"FINALIZADO\",\"usuarioId\":999,\"prioridad\":\"ALTA\"}","OPERADOR")
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(25))
                .andExpect(jsonPath("$.estado").value("FINALIZADO")).andExpect(jsonPath("$.prioridad").value("MEDIA"))
                .andExpect(jsonPath("$.usuarioId").value(7)).andExpect(jsonPath("$.tipoIncidenteId").value(5))
                .andExpect(jsonPath("$.descripcion").value("Obstáculo en la vía"))
                .andExpect(jsonPath("$.latitud").value(19.4326)).andExpect(jsonPath("$.longitud").value(-99.1332))
                .andExpect(jsonPath("$.fechaHoraReporte").exists()).andExpect(jsonPath("$.motivoCancelacion").isEmpty());
    }
    @Test void cancelaAmbosEstadosSinExigirAtencionesFinalizadasYRecortaMotivo() throws Exception {
        for(String origen:List.of("PENDIENTE","EN_ATENCION")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(origen,null)));
            when(repo.actualizarEstado(25,"CANCELADO","Sin apoyo requerido")).thenReturn(incidente("CANCELADO","Sin apoyo requerido"));
            enviar("25","{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"  Sin apoyo requerido  \"}","OPERADOR")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CANCELADO"))
                    .andExpect(jsonPath("$.motivoCancelacion").value("Sin apoyo requerido"));
        }
        verify(repo,never()).tieneAsignacionFinalizada(anyLong());
    }
    @Test void activasBloqueanAmbosDestinosYPrecedenLaFaltaDeFinalizadas() throws Exception {
        when(repo.tieneAsignacionesActivas(25)).thenReturn(true);
        for(String cuerpo:List.of("{\"estado\":\"FINALIZADO\"}","{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"Motivo\"}"))
            enviar("25",cuerpo,"OPERADOR").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Hay asignaciones activas; no se puede cerrar el incidente"));
        verify(repo,never()).tieneAsignacionFinalizada(anyLong());
        verify(repo,never()).actualizarEstado(anyLong(),anyString(),nullable(String.class));
    }
    @Test void sinFinalizadasNoSePuedeFinalizar() throws Exception {
        when(repo.tieneAsignacionFinalizada(25)).thenReturn(false);
        for(String origen:List.of("PENDIENTE","EN_ATENCION")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(origen,null)));
            enviar("25","{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Debe existir al menos una atención finalizada"));
        }
        verify(repo,never()).actualizarEstado(anyLong(),anyString(),nullable(String.class));
    }
    @Test void cerradosYRepeticionesNoSeModifican() throws Exception {
        for(String origen:List.of("FINALIZADO","CANCELADO")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(origen,origen.equals("CANCELADO")?"Previo":null)));
            for(String cuerpo:List.of("{\"estado\":\"FINALIZADO\"}","{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"Otro\"}"))
                enviar("25",cuerpo,"OPERADOR").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("El incidente ya está cerrado"));
        }
        verify(repo,never()).actualizarEstado(anyLong(),anyString(),nullable(String.class));
    }
    @Test void validaDestinoObligatorioYEstricto() throws Exception {
        for(String cuerpo:List.of("{}","{\"estado\":null}","{\"estado\":\"\"}","{\"estado\":\"finalizado\"}",
                "{\"estado\":\" FINALIZADO \"}","{\"estado\":\"PENDIENTE\"}","{\"estado\":\"EN_ATENCION\"}","{\"estado\":\"FINALIZADA\"}","{\"estado\":1}"))
            enviar("25",cuerpo,"OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El estado debe ser FINALIZADO o CANCELADO"));
        verifyNoInteractions(repo);
    }
    @Test void validaMotivoYNoConsultaIncidenteSiFalla() throws Exception {
        for(String cuerpo:List.of("{\"estado\":\"CANCELADO\"}","{\"estado\":\"CANCELADO\",\"motivoCancelacion\":null}",
                "{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"\"}","{\"estado\":\"CANCELADO\",\"motivoCancelacion\":\"   \"}"))
            enviar("25",cuerpo,"OPERADOR").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El motivo de cancelación es obligatorio"));
        for(String motivo:List.of("","Motivo"))
            enviar("25","{\"estado\":\"FINALIZADO\",\"motivoCancelacion\":\""+motivo+"\"}","OPERADOR")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El motivo de cancelación solo se permite al cancelar"));
        verify(repo,never()).buscarPorIdParaActualizar(anyLong());
    }
    @Test void validaJsonIdYExistencia() throws Exception {
        for(String cuerpo:List.of("{","","{\"estado\":[]}")) enviar("25",cuerpo,"OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El cuerpo de la solicitud falta o contiene JSON inválido"));
        for(String id:List.of("0","-1")) enviar(id,"{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El ID del incidente debe ser positivo"));
        for(String id:List.of("abc","9223372036854775808")) enviar(id,"{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Uno de los parámetros tiene un formato inválido"));
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.empty());
        enviar("25","{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("El incidente no existe"));
    }
    @Test void ciudadanoYAdminNoCierranInclusoConCuerpoInvalido() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) enviar("25","{}",rol).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        verifyNoInteractions(repo);
    }
    @Test void revalidaCuentaYRolActual() throws Exception {
        when(repo.operadorActivo(8)).thenReturn(false);
        enviar("25","{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        verify(repo,never()).buscarPorIdParaActualizar(anyLong());
    }
    @Test void faltaJwtTokenInvalidoYVencido() throws Exception {
        mvc.perform(put("/api/incidentes/25/estado").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Falta el token en el header Authorization"));
        String vencido=new JwtService("secreto-ficticio-cierre-local",-1).crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO","OPERADOR"));
        for(String valor:List.of("invalido",vencido)) mvc.perform(put("/api/incidentes/25/estado").header("Authorization","Bearer "+valor)
                .contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Token inválido o vencido"));
        verifyNoInteractions(repo);
    }
    @Test void erroresSqlNoExponenDetalles() throws Exception {
        when(repo.actualizarEstado(25,"FINALIZADO",null)).thenThrow(new DataIntegrityViolationException("detalle privado"));
        enviar("25","{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Los datos ya existen o no cumplen las restricciones de la base"));
        when(repo.operadorActivo(8)).thenThrow(new DataAccessResourceFailureException("detalle privado"));
        enviar("25","{\"estado\":\"FINALIZADO\"}","OPERADOR").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"));
    }
    @Test void preflightPutPermiteSoloOrigenConfigurado() throws Exception {
        mvc.perform(options("/api/incidentes/25/estado").header("Origin","https://rescatevialfr.vercel.app")
                .header("Access-Control-Request-Method","PUT").header("Access-Control-Request-Headers","authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://rescatevialfr.vercel.app"))
                .andExpect(header().string("Access-Control-Allow-Headers","authorization, content-type"));
        mvc.perform(options("/api/incidentes/25/estado").header("Origin","https://sitio-ajeno.example.invalid")
                .header("Access-Control-Request-Method","PUT")).andExpect(status().isForbidden());
        verifyNoInteractions(repo);
    }
}
