package com.example.rescatevial.controllers;
import com.example.rescatevial.dto.CrearIncidenteDTO;
import com.example.rescatevial.models.*;
import com.example.rescatevial.repositories.IncidenteRepository;
import com.example.rescatevial.services.JwtService;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration", "jwt.secreto=secreto-exclusivo-pruebas-reporte-ciudadano", "jwt.expiracion-horas=1"})
class ReporteCiudadanoTest extends com.example.rescatevial.support.CuentaAutorizadaTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean IncidenteRepository repo;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    static final String BODY="{\"descripcion\":\"Obstáculo en la vía\",\"latitud\":19.4326,\"longitud\":-99.1332,\"tipoIncidenteId\":1}";
    Incidente creado = new Incidente(25L,"Obstáculo en la vía",19.4326,-99.1332,null,"PENDIENTE",7L,1L,OffsetDateTime.parse("2026-11-28T18:00:00Z"),null);
    @BeforeEach void preparar() {
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
        when(repo.ciudadanoActivo(7)).thenReturn(true);
        when(repo.tipoActivo(1)).thenReturn(true);
        when(repo.crear(any(),eq(7L))).thenReturn(creado);
    }
    String token(String rol) { return "Bearer "+jwt.crearToken(new Usuario(7,"Prueba","test@example.invalid","hash","ACTIVO",rol)); }
    ResultActions enviar(String body,String rol) throws Exception {
        return mvc.perform(post("/api/incidentes").header("Authorization",token(rol)).contentType("application/json").content(body));
    }
    @Test void creaConIdentidadDelTokenYLocation() throws Exception {
        enviar(BODY,"CIUDADANO").andExpect(status().isCreated()).andExpect(header().string("Location","/api/incidentes/25"))
            .andExpect(jsonPath("$.id").value(25)).andExpect(jsonPath("$.usuarioId").value(7))
            .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.prioridad").isEmpty())
            .andExpect(jsonPath("$.fechaHoraReporte").exists());
        verify(repo).crear(any(CrearIncidenteDTO.class),eq(7L));
    }
    @Test void camposLibresNoSuplantanIdentidadNiEstado() throws Exception {
        enviar(BODY.replace("}",",\"usuarioId\":999,\"estado\":\"FINALIZADO\",\"prioridad\":\"ALTA\"}"),"CIUDADANO")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.usuarioId").value(7)).andExpect(jsonPath("$.prioridad").isEmpty());
        verify(repo).crear(any(),eq(7L));
    }
    @Test void sinTokenDevuelve401ConMessage() throws Exception {
        mvc.perform(post("/api/incidentes").contentType("application/json").content(BODY))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isNotEmpty());
        verifyNoInteractions(repo);
    }
    @Test void operadorYAdminNoCrean() throws Exception {
        for(String rol:List.of("OPERADOR","ADMINISTRADOR")) enviar(BODY,rol).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isNotEmpty());
        verifyNoInteractions(repo);
    }
    @Test void cuentaDesactivadaOConRolCambiadoNoCrea() throws Exception {
        when(repo.ciudadanoActivo(7)).thenReturn(false);
        enviar(BODY,"CIUDADANO").andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isNotEmpty());
        verify(repo,never()).crear(any(),anyLong());
    }
    @Test void tipoInexistenteOInactivoDevuelve400() throws Exception {
        when(repo.tipoActivo(1)).thenReturn(false);
        enviar(BODY,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El tipo de incidente no existe o está inactivo"));
        verify(repo,never()).crear(any(),anyLong());
    }
    @Test void falloDeBaseDevuelveJsonSinDetallesInternos() throws Exception {
        when(repo.ciudadanoActivo(7)).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("detalle interno"));
        enviar(BODY,"CIUDADANO").andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"));
    }
    @Test void validaCamposAntesDeGuardar() throws Exception {
        for(String body:List.of("{}",BODY.replace("Obstáculo en la vía","   "),BODY.replace("19.4326","91"),BODY.replace("-99.1332","-181"),BODY.replace("Id\":1","Id\":0"),"{",BODY.replace("19.4326","null"))) {
            enviar(body,"CIUDADANO").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isNotEmpty());
        }
        verifyNoInteractions(repo);
    }
    @Test void ciudadanoSoloVeLoPropio() throws Exception {
        when(repo.listarPropios(7)).thenReturn(List.of(creado));
        mvc.perform(get("/api/incidentes").header("Authorization",token("CIUDADANO")))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].usuarioId").value(7));
        verify(repo,never()).listar();
        when(repo.buscarPorId(25)).thenReturn(Optional.of(new Incidente(25L,"Ajeno",0,0,null,"PENDIENTE",8L,1L,creado.fechaHoraReporte(),null)));
        mvc.perform(get("/api/incidentes/25").header("Authorization",token("CIUDADANO")))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(get("/api/incidentes/pendientes").header("Authorization",token("CIUDADANO"))).andExpect(status().isForbidden());
    }
}
