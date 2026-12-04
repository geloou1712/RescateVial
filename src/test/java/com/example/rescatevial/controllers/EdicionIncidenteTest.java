package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.EditarIncidenteDTO;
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
        "jwt.secreto=secreto-ficticio-edicion-local", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class EdicionIncidenteTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean IncidenteRepository repo;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    static final String CUERPO="{\"descripcion\":\"Reporte editado\",\"latitud\":19.4326,\"longitud\":-99.1332,\"tipoIncidenteId\":5}";
    Incidente incidente(String estado,long usuarioId) {
        return new Incidente(25L,"Reporte editado",19.4326,-99.1332,"ALTA",estado,usuarioId,5L,
                OffsetDateTime.parse("2026-12-03T16:00:00Z"),null);
    }
    String token(String rol) {
        return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","test@example.invalid","sin-login","ACTIVO",rol));
    }
    ResultActions enviar(String id,String cuerpo,String rol) throws Exception {
        return mvc.perform(put("/api/incidentes/"+id).header("Authorization",token(rol)).contentType("application/json").content(cuerpo));
    }
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(repo.ciudadanoActivo(8)).thenReturn(true);
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente("PENDIENTE",8)));
        when(repo.tipoActivo(5)).thenReturn(true);
        when(repo.editar(eq(25L),any(EditarIncidenteDTO.class))).thenReturn(incidente("PENDIENTE",8));
    }
    @Test void devuelveIncidenteCompletoYConservaPrioridad() throws Exception {
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isOk()).andExpect(jsonPath("$.id").value(25))
                .andExpect(jsonPath("$.descripcion").value("Reporte editado"))
                .andExpect(jsonPath("$.latitud").value(19.4326)).andExpect(jsonPath("$.longitud").value(-99.1332))
                .andExpect(jsonPath("$.tipoIncidenteId").value(5)).andExpect(jsonPath("$.usuarioId").value(8))
                .andExpect(jsonPath("$.prioridad").value("ALTA")).andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.fechaHoraReporte").exists()).andExpect(jsonPath("$.motivoCancelacion").isEmpty());
    }
    @Test void camposOperativosExtraNoLleganAlDtoNiCambianIdentidad() throws Exception {
        String extra=CUERPO.substring(0,CUERPO.length()-1)+",\"id\":999,\"usuarioId\":999,\"estado\":\"FINALIZADO\",\"prioridad\":null,\"fechaHoraReporte\":\"1900-01-01T00:00:00Z\",\"motivoCancelacion\":\"Forzado\"}";
        enviar("25",extra,"CIUDADANO").andExpect(status().isOk()).andExpect(jsonPath("$.id").value(25))
                .andExpect(jsonPath("$.usuarioId").value(8)).andExpect(jsonPath("$.prioridad").value("ALTA"))
                .andExpect(jsonPath("$.estado").value("PENDIENTE"));
        verify(repo).editar(eq(25L),argThat(d->d.tipoIncidenteId()==5&&d.descripcion().equals("Reporte editado")));
    }
    @Test void peticionIdenticaEsValidaMientrasSigaPendiente() throws Exception {
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isOk());
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isOk());
        verify(repo,times(2)).editar(eq(25L),any(EditarIncidenteDTO.class));
    }
    @Test void soloPropietarioPuedeEditarInclusoSiYaNoEstaPendiente() throws Exception {
        for(String estado:List.of("PENDIENTE","EN_ATENCION","FINALIZADO","CANCELADO")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(estado,7)));
            enviar("25",CUERPO,"CIUDADANO").andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("No tienes permiso para editar este incidente"));
        }
        verify(repo,never()).tipoActivo(anyLong());verify(repo,never()).editar(anyLong(),any());
    }
    @Test void otrosEstadosBloqueanInclusoDatosIdenticos() throws Exception {
        for(String estado:List.of("EN_ATENCION","FINALIZADO","CANCELADO")) {
            when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.of(incidente(estado,8)));
            enviar("25",CUERPO,"CIUDADANO").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Solo se pueden editar incidentes PENDIENTE"));
        }
        verify(repo,never()).tipoActivo(anyLong());verify(repo,never()).editar(anyLong(),any());
    }
    @Test void tipoInactivoOInexistenteRechazadoAunqueSeaElActual() throws Exception {
        when(repo.tipoActivo(5)).thenReturn(false);
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El tipo de incidente no existe o está inactivo"));
        verify(repo,never()).editar(anyLong(),any());
    }
    @Test void descripcionObligatoriaComoEnCreacion() throws Exception {
        for(String fragmento:List.of("","\"descripcion\":null,","\"descripcion\":\"\",","\"descripcion\":\"   \",")) {
            enviar("25","{"+fragmento+"\"latitud\":0,\"longitud\":0,\"tipoIncidenteId\":5}","CIUDADANO")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La descripción es obligatoria"));
        }
        verifyNoInteractions(repo);
    }
    @Test void coordenadasObligatoriasYConLimites() throws Exception {
        for(String fragmento:List.of("","\"latitud\":null,")) enviar("25","{\"descripcion\":\"Válida\","+fragmento+"\"longitud\":0,\"tipoIncidenteId\":5}","CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La latitud es obligatoria"));
        for(String fragmento:List.of("","\"longitud\":null,")) enviar("25","{\"descripcion\":\"Válida\",\"latitud\":0,"+fragmento+"\"tipoIncidenteId\":5}","CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La longitud es obligatoria"));
        for(String n:List.of("90.000001","-90.000001")) enviar("25",CUERPO.replace("19.4326",n),"CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La latitud debe estar entre -90 y 90"));
        for(String n:List.of("180.000001","-180.000001")) enviar("25",CUERPO.replace("-99.1332",n),"CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La longitud debe estar entre -180 y 180"));
        verifyNoInteractions(repo);
    }
    @Test void aceptaLimitesGeograficosInclusivos() throws Exception {
        for(String lat:List.of("-90","90"))for(String lon:List.of("-180","180"))
            enviar("25",CUERPO.replace("19.4326",lat).replace("-99.1332",lon),"CIUDADANO").andExpect(status().isOk());
    }
    @Test void tipoObligatorioPositivo() throws Exception {
        for(String fragmento:List.of(""," ,\"tipoIncidenteId\":null")) enviar("25","{\"descripcion\":\"Válida\",\"latitud\":0,\"longitud\":0"+fragmento+"}","CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El tipo de incidente es obligatorio"));
        for(String n:List.of("0","-1")) enviar("25",CUERPO.replace("\"tipoIncidenteId\":5","\"tipoIncidenteId\":"+n),"CIUDADANO")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El ID del tipo debe ser positivo"));
        verifyNoInteractions(repo);
    }
    @Test void validaFormatoJsonEId() throws Exception {
        for(String cuerpo:List.of("","{",CUERPO.replace("19.4326","\"NaN\""),CUERPO.replace("5}","9223372036854775808}")))
            enviar("25",cuerpo,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El cuerpo de la solicitud falta o contiene JSON inválido"));
        for(String id:List.of("0","-1")) enviar(id,CUERPO,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El ID del incidente debe ser positivo"));
        for(String id:List.of("abc","9223372036854775808")) enviar(id,CUERPO,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Uno de los parámetros tiene un formato inválido"));
        verify(repo,never()).editar(anyLong(),any());
    }
    @Test void incidenteInexistenteEs404() throws Exception {
        when(repo.buscarPorIdParaActualizar(25)).thenReturn(Optional.empty());
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("El incidente no existe"));
        verify(repo,never()).editar(anyLong(),any());
    }
    @Test void soloCiudadanoDelTokenPuedeEditar() throws Exception {
        for(String rol:List.of("OPERADOR","ADMINISTRADOR")) enviar("25","{}",rol).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));
        verifyNoInteractions(repo);
    }
    @Test void cuentaORolActualNoAutorizadosSon403() throws Exception {
        when(repo.ciudadanoActivo(8)).thenReturn(false);
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        verify(repo,never()).buscarPorIdParaActualizar(anyLong());
    }
    @Test void jwtFaltanteInvalidoYVencidoSon401() throws Exception {
        mvc.perform(put("/api/incidentes/25").contentType("application/json").content(CUERPO)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Falta el token en el header Authorization"));
        String vencido=new JwtService("secreto-ficticio-edicion-local",-1).crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO","CIUDADANO"));
        for(String t:List.of("invalido",vencido))mvc.perform(put("/api/incidentes/25").header("Authorization","Bearer "+t).contentType("application/json").content(CUERPO))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Token inválido o vencido"));
        verifyNoInteractions(repo);
    }
    @Test void erroresDeBaseNoExponenDetalles() throws Exception {
        when(repo.editar(eq(25L),any())).thenThrow(new DataIntegrityViolationException("SQL privado"));
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Los datos ya existen o no cumplen las restricciones de la base"));
        when(repo.ciudadanoActivo(8)).thenThrow(new DataAccessResourceFailureException("SQL privado"));
        enviar("25",CUERPO,"CIUDADANO").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"));
    }
    @Test void corsPutPermiteOrigenConfiguradoYRechazaAjeno() throws Exception {
        mvc.perform(options("/api/incidentes/25").header("Origin","https://rescatevialfr.vercel.app").header("Access-Control-Request-Method","PUT")
                .header("Access-Control-Request-Headers","authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","https://rescatevialfr.vercel.app"))
                .andExpect(header().string("Access-Control-Allow-Headers","authorization, content-type"));
        mvc.perform(options("/api/incidentes/25").header("Origin","https://sitio-ajeno.example.invalid").header("Access-Control-Request-Method","PUT"))
                .andExpect(status().isForbidden());verifyNoInteractions(repo);
    }
}
