package com.example.rescatevial.repositories;

import com.example.rescatevial.models.TipoUnidad;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class TipoUnidadRepository {

    private final JdbcTemplate jdbc;

    public TipoUnidadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<TipoUnidad> MAPPER = (rs, fila) ->
            new TipoUnidad(
                    rs.getLong("id"),
                    rs.getString("nombre"),
                    rs.getString("descripcion")
            );

    public List<TipoUnidad> listarActivos() {
        return jdbc.query(
                "SELECT id, nombre, descripcion FROM public.tipos_unidad "
                        + "WHERE activo = TRUE ORDER BY nombre",
                MAPPER
        );
    }
}
