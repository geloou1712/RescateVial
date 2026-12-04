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

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration", "jwt.secreto=secreto-exclusivo-pruebas-prioridad", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class PrioridadIncidenteTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean IncidenteRepository repo;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    Incidente incidente(String estado, String prioridad) {
        return new Incidente(25L,"Obstáculo en la vía",19.4326,-99.1332,prioridad,estado,7L,5L,
                OffsetDateTime.parse("2026-11-28T18:00:00Z"),null);
    }
    String token(String rol) {
        return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO",rol));
    }
    ResultActions enviar(String id, String body, String rol) throws Exception {
        return mvc.perform(put("/api/incidentes/"+id+"/prioridad").header("Authorization",token(rol))
                .contentType("application/json").content(body));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(repo.operadorActivo(8)).thenReturn(true);
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente("PENDIENTE",null)));
    }
    @Test void aceptaTresPrioridadesEnAmbosEstadosYDevuelveIncidenteCompleto() throws Exception {
        for(String estado:List.of("PENDIENTE","EN_ATENCION")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(estado,null)));
            for(String prioridad:List.of("BAJA","MEDIA","ALTA")) {
                when(repo.actualizarPrioridad(25,prioridad)).thenReturn(incidente(estado,prioridad));
                enviar("25","{\"prioridad\":\""+prioridad+"\"}","OPERADOR").andExpect(status().isOk())
                        .andExpect(jsonPath("$.id").value(25)).andExpect(jsonPath("$.prioridad").value(prioridad))
                        .andExpect(jsonPath("$.estado").value(estado)).andExpect(jsonPath("$.usuarioId").value(7))
                        .andExpect(jsonPath("$.tipoIncidenteId").value(5)).andExpect(jsonPath("$.fechaHoraReporte").exists());
            }
        }
    }
    @Test void repetirPrioridadEsValido() throws Exception {
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente("PENDIENTE","ALTA")));
        when(repo.actualizarPrioridad(25,"ALTA")).thenReturn(incidente("PENDIENTE","ALTA"));
        enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isOk());
        enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isOk());
    }
    @Test void cerradoNoSeModifica() throws Exception {
        for(String estado:List.of("FINALIZADO","CANCELADO")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(estado,"MEDIA")));
            enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION"));
        }
        verify(repo,never()).actualizarPrioridad(anyLong(),anyString());
    }
    @Test void validaPrioridadObligatoriaYEstricta() throws Exception {
        for(String body:List.of("{}","{\"prioridad\":null}","{\"prioridad\":\"\"}","{\"prioridad\":\"alta\"}",
                "{\"prioridad\":\"URGENTE\"}","{\"prioridad\":\" ALTA \"}","{\"prioridad\":1}")) {
            enviar("25",body,"OPERADOR").andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("La prioridad debe ser BAJA, MEDIA o ALTA"));
        }
        verifyNoInteractions(repo);
    }
    @Test void jsonInvalidoOCuerpoAusenteDevuelveMessage() throws Exception {
        enviar("25","{","OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El cuerpo de la solicitud falta o contiene JSON inválido"));
        enviar("25","","OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El cuerpo de la solicitud falta o contiene JSON inválido"));
        verifyNoInteractions(repo);
    }
    @Test void validaIdPositivoYFormato() throws Exception {
        for(String id:List.of("0","-1")) enviar(id,"{\"prioridad\":\"ALTA\"}","OPERADOR")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El ID del incidente debe ser positivo"));
        enviar("abc","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Uno de los parámetros tiene un formato inválido"));
        verify(repo,never()).actualizarPrioridad(anyLong(),anyString());
    }
    @Test void inexistenteDevuelve404() throws Exception {
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.empty());
        enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("El incidente no existe"));
        verify(repo,never()).actualizarPrioridad(anyLong(),anyString());
    }
    @Test void ciudadanoYAdminNoPuedenPriorizar() throws Exception {
        for(String rol:List.of("CIUDADANO","ADMINISTRADOR")) enviar("25","{\"prioridad\":\"ALTA\"}",rol)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        verifyNoInteractions(repo);
    }
    @Test void cuentaInactivaEliminadaORolCambiadoDevuelve403() throws Exception {
        when(repo.operadorActivo(8)).thenReturn(false);
        enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Se requiere una cuenta operadora activa para modificar la prioridad"));
        verify(repo,never()).buscarPorIdParaActualizar(anyLong());
    }
    @Test void tokenFaltanteInvalidoYVencidoDevuelven401() throws Exception {
        mvc.perform(put("/api/incidentes/25/prioridad").contentType("application/json").content("{\"prioridad\":\"ALTA\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Falta el token en el header Authorization"));
        String vencido=new JwtService("secreto-exclusivo-pruebas-prioridad",-1)
                .crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO","OPERADOR"));
        for(String t:List.of("invalido",vencido)) mvc.perform(put("/api/incidentes/25/prioridad").header("Authorization","Bearer "+t)
                .contentType("application/json").content("{\"prioridad\":\"ALTA\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Token inválido o vencido"));
        verifyNoInteractions(repo);
    }
    @Test void falloDeBaseDevuelve503ConMessageSeguro() throws Exception {
        when(repo.operadorActivo(8)).thenThrow(new DataAccessResourceFailureException("detalle SQL privado"));
        enviar("25","{\"prioridad\":\"ALTA\"}","OPERADOR").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"));
    }
    @Test void preflightPutConAuthorizationDesdeVercelEsValido() throws Exception {
        mvc.perform(options("/api/incidentes/25/prioridad").header("Origin","https://rescatevialfr.vercel.app")
                .header("Access-Control-Request-Method","PUT").header("Access-Control-Request-Headers","authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://rescatevialfr.vercel.app"));
        verifyNoInteractions(repo);
    }
}
