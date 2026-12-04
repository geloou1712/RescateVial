package com.example.rescatevial.security;

import com.example.rescatevial.models.Usuario;
import com.example.rescatevial.repositories.CuentaRepository;
import com.example.rescatevial.repositories.UsuarioRepository;
import com.example.rescatevial.services.JwtService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "jwt.secreto=secreto-ficticio-seguridad-http", "jwt.expiracion-horas=1", "app.cors.origenes=https://rescatevialfr.vercel.app"})
class SeguridadCuentasHttpTest {
    @MockitoBean JdbcTemplate jdbc;
    @MockitoBean CuentaRepository cuentas;
    @MockitoBean UsuarioRepository usuarios;
    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    MockMvc mvc;
    static final String ORIGEN="https://rescatevialfr.vercel.app";
    static final String BASE="\"name\":\"Ana Prueba\",\"email\":\"ana@example.invalid\",\"password\":\" clave123 \"";
    Usuario usuario(String rol,String estado) {return new Usuario(8,"Prueba","ana@example.invalid",new BCryptPasswordEncoder().encode("clave123"),estado,rol);}
    String token(String rol){return "Bearer "+jwt.crearToken(new Usuario(8,"Prueba","ana@example.invalid","hash","ACTIVO",rol));}
    @BeforeEach void preparar(){mvc=MockMvcBuilders.webAppContextSetup(context).build();}

    @Test void registroRechazaTodosLosRolesOperativosYDesconocidosSinConsultarNiCrear() throws Exception {
        for(String rol:List.of("operador"," OPERADOR ","administrador","AdMiNiStRaDoR","admin","DESCONOCIDO"))
            mvc.perform(post("/api/auth/registro").contentType("application/json").content("{"+BASE+",\"role\":\""+rol+"\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("El registro público solo permite cuentas de ciudadano"));
        verifyNoInteractions(usuarios,cuentas);
    }
    @Test void registroCompatibleSiempreUsaConstanteCiudadanoYNoRecortaPassword() throws Exception {
        when(cuentas.bloquearRolActivo("CIUDADANO")).thenReturn(true);
        when(usuarios.crear(anyString(),anyString(),anyString(),eq("CIUDADANO"))).thenReturn(new Usuario(9,"Ana Prueba","ana@example.invalid","hash","ACTIVO","CIUDADANO"));
        for(String fragmento:List.of("",",\"role\":null",",\"role\":\"\"",",\"role\":\"  \"",",\"role\":\"ciudadano\"",",\"role\":\" CIUDADANO \""))
            mvc.perform(post("/api/auth/registro").contentType("application/json").content("{"+BASE+fragmento+",\"estado\":\"ACTIVO\",\"id_rol\":1}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("ciudadano"))
                    .andExpect(jsonPath("$.roles[0]").value("ciudadano")).andExpect(jsonPath("$.password").doesNotExist()).andExpect(jsonPath("$.contrasenaHash").doesNotExist());
        verify(usuarios,times(6)).crear(eq("Ana Prueba"),eq("ana@example.invalid"),argThat(hash->new BCryptPasswordEncoder().matches(" clave123 ",hash)),eq("CIUDADANO"));
        verify(cuentas,never()).cuentaActivaConRol(anyInt(),anyString());
    }
    @Test void registroValidaRolDisponibleEmailDuplicadoYCuerpo() throws Exception {
        mvc.perform(post("/api/auth/registro").contentType("application/json").content("{"+BASE+"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("El rol CIUDADANO está inactivo o no existe"));
        when(cuentas.bloquearRolActivo("CIUDADANO")).thenReturn(true);when(usuarios.existeCorreo("ana@example.invalid")).thenReturn(true);
        mvc.perform(post("/api/auth/registro").contentType("application/json").content("{"+BASE+"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Ya existe una cuenta con ese email"));
        mvc.perform(post("/api/auth/registro").contentType("application/json").content("{\"name\":\"Ana\",\"email\":\"ana@example.invalid\",\"password\":\"123\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El password debe tener al menos 6 caracteres"));
        mvc.perform(post("/api/auth/registro").contentType("application/json").content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El cuerpo de la solicitud falta o contiene JSON inválido"));
        verify(usuarios,never()).crear(anyString(),anyString(),anyString(),anyString());
    }
    record Ruta(String metodo,String path,String rol) {}
    static List<Ruta> protegidas(){return List.of(
            new Ruta("GET","/api/auth/yo","CIUDADANO"),new Ruta("GET","/api/incidentes","CIUDADANO"),
            new Ruta("GET","/api/incidentes/1","CIUDADANO"),new Ruta("GET","/api/incidentes/pendientes","OPERADOR"),
            new Ruta("GET","/api/asignaciones","CIUDADANO"),new Ruta("GET","/api/asignaciones/1","CIUDADANO"),
            new Ruta("GET","/api/unidades","CIUDADANO"),new Ruta("GET","/api/unidades/1","CIUDADANO"),
            new Ruta("GET","/api/unidades/disponibles","OPERADOR"),new Ruta("GET","/api/servicios-apoyo","CIUDADANO"),
            new Ruta("GET","/api/servicios-apoyo/1","CIUDADANO"),new Ruta("GET","/api/tipos-incidente","CIUDADANO"),
            new Ruta("GET","/api/tipos-incidente/1","CIUDADANO"),new Ruta("GET","/api/usuarios","ADMINISTRADOR"),
            new Ruta("GET","/api/usuarios/1","ADMINISTRADOR"),new Ruta("POST","/api/incidentes","CIUDADANO"),
            new Ruta("PUT","/api/incidentes/1","CIUDADANO"),new Ruta("PUT","/api/incidentes/1/prioridad","OPERADOR"),
            new Ruta("PUT","/api/incidentes/1/estado","OPERADOR"),new Ruta("POST","/api/asignaciones","OPERADOR"),
            new Ruta("PUT","/api/asignaciones/1/estado","OPERADOR"),new Ruta("POST","/api/usuarios","ADMINISTRADOR"),
            new Ruta("POST","/api/tipos-incidente","ADMINISTRADOR"),new Ruta("POST","/api/unidades","CIUDADANO"),
            new Ruta("POST","/api/servicios-apoyo","CIUDADANO"));}
    @Test void todasLasRutasProtegidasRechazanCuentaActualInvalidaAntesDelDto() throws Exception {
        for(var ruta:protegidas())mvc.perform(request(org.springframework.http.HttpMethod.valueOf(ruta.metodo()),ruta.path())
                .header("Authorization",token(ruta.rol())).header("Origin",ORIGEN).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"))
                .andExpect(header().string("Access-Control-Allow-Origin",ORIGEN));
    }
    @Test void perfilAutorizadoMantieneContratoSinHash() throws Exception {
        when(cuentas.cuentaActivaConRol(8,"CIUDADANO")).thenReturn(true);when(usuarios.buscarPorId(8)).thenReturn(Optional.of(usuario("CIUDADANO","ACTIVO")));
        mvc.perform(get("/api/auth/yo").header("Authorization",token("CIUDADANO"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ciudadano")).andExpect(jsonPath("$.roles[0]").value("ciudadano")).andExpect(jsonPath("$.contrasenaHash").doesNotExist());
    }
    @Test void noSustituyePermisoDeRutaPorLaComprobacionDeCuenta() throws Exception {
        mvc.perform(get("/api/usuarios").header("Authorization",token("CIUDADANO"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("No tienes permiso para esta acción"));verifyNoInteractions(cuentas);
    }
    @Test void jwtFaltanteInvalidoYVencidoNoConsultanCuenta() throws Exception {
        mvc.perform(get("/api/auth/yo")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Falta el token en el header Authorization"));
        String vencido=new JwtService("secreto-ficticio-seguridad-http",-1).crearToken(new Usuario(8,"Prueba","test@example.invalid","hash","ACTIVO","CIUDADANO"));
        for(String t:List.of("invalido",vencido))mvc.perform(get("/api/auth/yo").header("Authorization","Bearer "+t))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Token inválido o vencido"));verifyNoInteractions(cuentas);
    }
    @Test void saludYPreflightPermanecenPublicosSinConsultarCuenta() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
        mvc.perform(options("/api/incidentes/1/estado").header("Origin",ORIGEN).header("Access-Control-Request-Method","PUT")
                .header("Access-Control-Request-Headers","authorization,content-type")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin",ORIGEN)).andExpect(header().string("Access-Control-Allow-Headers","authorization, content-type"));
        mvc.perform(options("/api/auth/registro").header("Origin",ORIGEN).header("Access-Control-Request-Method","POST")
                .header("Access-Control-Request-Headers","content-type")).andExpect(status().isOk());verifyNoInteractions(cuentas);
    }
    @Test void falloDeCuentaEs503ConCorsNuncaAccesoO401() throws Exception {
        when(cuentas.cuentaActivaConRol(anyInt(),anyString())).thenThrow(new DataAccessResourceFailureException("SQL privado"));
        mvc.perform(get("/api/unidades").header("Authorization",token("CIUDADANO")).header("Origin",ORIGEN))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"))
                .andExpect(header().string("Access-Control-Allow-Origin",ORIGEN));
    }
    @Test void loginConservaRolesExistentesYRechazaRolesInactivos() throws Exception {
        for(String rol:List.of("CIUDADANO","OPERADOR","ADMINISTRADOR")){
            when(usuarios.buscarPorCorreo("ana@example.invalid")).thenReturn(Optional.of(usuario(rol,"ACTIVO")));
            when(cuentas.cuentaActivaConRol(8,rol)).thenReturn(true);
            mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"email\":\"ana@example.invalid\",\"password\":\"clave123\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.user.role").value(rol.toLowerCase(Locale.ROOT)));
            when(cuentas.cuentaActivaConRol(8,rol)).thenReturn(false);
            mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"email\":\"ana@example.invalid\",\"password\":\"clave123\"}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta no está activa o su rol cambió"));
        }
    }
    @Test void loginDistingueCredencialesCuentaInactivaYBaseNoDisponible() throws Exception {
        when(usuarios.buscarPorCorreo(anyString())).thenReturn(Optional.empty());
        login().andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Email o password incorrectos"));
        when(usuarios.buscarPorCorreo(anyString())).thenReturn(Optional.of(usuario("CIUDADANO","INACTIVO")));
        login().andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La cuenta está inactiva"));
        when(usuarios.buscarPorCorreo(anyString())).thenThrow(new DataAccessResourceFailureException("detalle privado"));
        login().andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.message").value("No se pudo completar la operación en la base de datos. Intenta de nuevo"));
    }
    org.springframework.test.web.servlet.ResultActions login() throws Exception {
        return mvc.perform(post("/api/auth/login").contentType("application/json").content("{\"email\":\"ana@example.invalid\",\"password\":\"clave123\"}"));
    }
}
