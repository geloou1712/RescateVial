package com.example.rescatevial.repositories;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class CuentaRepository {
    private final JdbcTemplate jdbc;
    public CuentaRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean cuentaActivaConRol(int id, String rol) {
        // En una escritura, el servicio transaccional conserva estos bloqueos
        // hasta el commit. En el interceptor solo valida la cuenta al entrar.
        return !jdbc.queryForList("""
                SELECT u.id FROM public.usuarios u JOIN public.roles r ON r.id_rol = u.id_rol
                WHERE u.id = ? AND u.estado = 'ACTIVO' AND r.nombre_rol = ? AND r.estado = 'ACTIVO'
                FOR SHARE OF u, r
                """, Long.class, id, rol).isEmpty();
    }

    public boolean bloquearRolActivo(String rol) {
        return !jdbc.queryForList("SELECT id_rol FROM public.roles WHERE nombre_rol = ? AND estado = 'ACTIVO' FOR SHARE",
                Long.class, rol).isEmpty();
    }
}
