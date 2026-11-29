package com.example.rescatevial.repositories;
import com.example.rescatevial.dto.*;
import com.example.rescatevial.services.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.transaction.AfterTransaction;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties={"spring.sql.init.mode=never"})
@EnabledIfEnvironmentVariable(named="RV_DB_TESTS",matches="true")
@Transactional
class ReportePostgresTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired UsuarioRepository usuarios;
    @Autowired JwtService jwt;
    @Autowired WebApplicationContext context;
    private Long reporteId;
    private Long tipoId;
    private Long inactivoId;
    @AfterTransaction void confirmaRollback() {
        if (inactivoId != null) assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM public.tipos_incidente WHERE id = ?", Integer.class, inactivoId));
        if (reporteId != null) assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM public.incidentes WHERE id = ?", Integer.class, reporteId));
        if (tipoId != null) assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM public.tipos_incidente WHERE id = ?", Integer.class, tipoId));
    }
    @Test void creaPorHttpYLeeDesdeOtraInstanciaDeRepositorioConRollback() throws Exception {
        var usuario=usuarios.buscarPorCorreo(System.getenv("TEST_CIUDADANO_EMAIL")).orElseThrow();
        assertEquals("CIUDADANO",usuario.rol());
        // Fixture revertido junto con el reporte; no se carga el catálogo de producción.
        Long tipo=jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre, descripcion) VALUES (?, ?) RETURNING id",Long.class,
            "PRUEBA-ROLLBACK-"+java.util.UUID.randomUUID(), "Tipo temporal para prueba transaccional");
        assertNotNull(tipo);
        tipoId = tipo;
        var mvc=MockMvcBuilders.webAppContextSetup(context).build();
        inactivoId = jdbc.queryForObject("INSERT INTO public.tipos_incidente (nombre, descripcion, activo) VALUES (?, ?, FALSE) RETURNING id", Long.class,
            "PRUEBA-INACTIVO-"+java.util.UUID.randomUUID(), "Tipo inactivo temporal");
        String bearer = "Bearer "+jwt.crearToken(usuario);
        mvc.perform(get("/api/tipos-incidente").header("Authorization", bearer))
            .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == "+tipo+")]").isNotEmpty())
            .andExpect(jsonPath("$[?(@.id == "+inactivoId+")]").isEmpty());
        mvc.perform(get("/api/tipos-incidente/"+tipo).header("Authorization", bearer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(tipo));
        mvc.perform(get("/api/tipos-incidente/"+inactivoId).header("Authorization", bearer))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").isNotEmpty());
        String body="{\"descripcion\":\"Prueba transaccional reporte ciudadano\",\"latitud\":19.4326,\"longitud\":-99.1332,\"tipoIncidenteId\":"+tipo+"}";
        var result=mvc.perform(post("/api/incidentes").header("Authorization","Bearer "+jwt.crearToken(usuario)).contentType("application/json").content(body))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.usuarioId").value(usuario.id()))
            .andExpect(jsonPath("$.estado").value("PENDIENTE")).andExpect(jsonPath("$.prioridad").isEmpty()).andReturn();
        String location=result.getResponse().getHeader("Location");
        assertNotNull(location);
        long id=Long.parseLong(location.substring(location.lastIndexOf('/')+1));
        reporteId = id;
        var guardado=new IncidenteRepository(jdbc).buscarPorId(id).orElseThrow();
        assertNull(guardado.prioridad()); assertNotNull(guardado.fechaHoraReporte());
        assertEquals((long)usuario.id(),guardado.usuarioId());
        mvc.perform(get(location).header("Authorization","Bearer "+jwt.crearToken(usuario))).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        System.out.println("Reporte PostgreSQL verificado: HTTP 201, Location, lectura SQL y detalle HTTP. Rollback al terminar.");
    }
}
