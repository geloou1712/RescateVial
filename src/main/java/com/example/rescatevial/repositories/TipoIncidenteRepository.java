package com.example.rescatevial.repositories;

import com.example.rescatevial.dto.CrearTipoIncidenteDTO;
import com.example.rescatevial.models.TipoIncidente;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class TipoIncidenteRepository {

    private final JdbcTemplate jdbc;

    private static final RowMapper<TipoIncidente> MAPPER = (rs, fila) ->
            new TipoIncidente(
                    rs.getLong("id"),
                    rs.getString("nombre"),
                    rs.getString("descripcion")
            );

    public TipoIncidenteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TipoIncidente> listarActivos() {
        return jdbc.query("""
                SELECT id, nombre, descripcion
                FROM public.tipos_incidente
                WHERE activo = TRUE
                ORDER BY id
                """, MAPPER);
    }

    public Optional<TipoIncidente> buscarActivo(long id) {
        return jdbc.query("""
                SELECT id, nombre, descripcion
                FROM public.tipos_incidente
                WHERE id = ? AND activo = TRUE
                """, MAPPER, id).stream().findFirst();
    }

    public TipoIncidente crear(CrearTipoIncidenteDTO datos) {
        return jdbc.queryForObject("""
                INSERT INTO public.tipos_incidente (nombre, descripcion)
                VALUES (?, ?)
                RETURNING id, nombre, descripcion
                """, MAPPER, datos.nombre().strip(), datos.descripcion().strip());
    }

    public Optional<TipoIncidente> actualizar(long id, CrearTipoIncidenteDTO datos) {
        return jdbc.query("""
                UPDATE public.tipos_incidente
                SET nombre = ?, descripcion = ?
                WHERE id = ? AND activo = TRUE
                RETURNING id, nombre, descripcion
                """,
                MAPPER,
                datos.nombre().strip(),
                datos.descripcion().strip(),
                id
        ).stream().findFirst();
    }

    public boolean desactivar(long id) {
        return jdbc.update("""
                UPDATE public.tipos_incidente
                SET activo = FALSE
                WHERE id = ? AND activo = TRUE
                """, id) > 0;
    }
}
