package com.example.rescatevial.controllers;

import com.example.rescatevial.models.*;
import com.example.rescatevial.repositories.TipoIncidenteRepository;
import com.example.rescatevial.services.JwtService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration", "jwt.secreto=secreto-exclusivo-pruebas-tipos", "jwt.expiracion-horas=1"})
class TiposIncidenteTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean TipoIncidenteRepository repo;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    @BeforeEach void preparar() { mvc=MockMvcBuilders.webAppContextSetup(context).build(); }
    String token(String rol) { return "Bearer "+jwt.crearToken(new Usuario(7,"Prueba","test@example.invalid","hash","ACTIVO",rol)); }
    @Test void listaCatalogoPersistenteConMismoContrato() throws Exception {
        when(repo.listarActivos()).thenReturn(List.of(new TipoIncidente(35L,"Choque","Colisión")));
        mvc.perform(get("/api/tipos-incidente").header("Authorization",token("CIUDADANO")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(35)).andExpect(jsonPath("$[0].nombre").value("Choque"));
        verify(repo).listarActivos();
    }
    @Test void requiereTokenYDevuelve404ConMessage() throws Exception {
        mvc.perform(get("/api/tipos-incidente")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isNotEmpty());
        when(repo.buscarActivo(999)).thenReturn(Optional.empty());
        mvc.perform(get("/api/tipos-incidente/999").header("Authorization",token("CIUDADANO")))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").isNotEmpty());
    }
    @Test void soloAdminCreaTiposEnBase() throws Exception {
        String body="{\"nombre\":\"Prueba\",\"descripcion\":\"Descripción\"}";
        for(String rol:List.of("CIUDADANO","OPERADOR")) {
            mvc.perform(post("/api/tipos-incidente").header("Authorization",token(rol)).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        }
        verify(repo,never()).crear(any());
        when(repo.crear(any())).thenReturn(new TipoIncidente(36L,"Prueba","Descripción"));
        mvc.perform(post("/api/tipos-incidente").header("Authorization",token("ADMINISTRADOR")).contentType("application/json").content(body))
            .andExpect(status().isCreated()).andExpect(header().string("Location","/api/tipos-incidente/36"));
        verify(repo).crear(any());
    }
    @Test void validaAltaAntesDeAccederABase() throws Exception {
        mvc.perform(post("/api/tipos-incidente").header("Authorization",token("ADMINISTRADOR")).contentType("application/json").content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        verifyNoInteractions(repo);
    }
}
