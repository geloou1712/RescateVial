package com.example.rescatevial.repositories;

import com.example.rescatevial.models.Unidad;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class UnidadDisponibilidadRepository {

    private final JdbcTemplate jdbc;

    static final String CAMPOS = """
            id, nombre, codigo_unidad, tipo_unidad_id, servicio_apoyo_id,
            estado, capacidad, placas, marca, modelo, latitud, longitud,
            ultima_actualizacion_ubicacion
            """;

    static final RowMapper<Unidad> MAPPER = (rs, fila) -> new Unidad(
            rs.getLong("id"),
            rs.getString("nombre"),
            rs.getString("codigo_unidad"),
            rs.getLong("tipo_unidad_id"),
            rs.getLong("servicio_apoyo_id"),
            rs.getString("estado"),
            rs.getObject("capacidad", Integer.class),
            rs.getString("placas"),
            rs.getString("marca"),
            rs.getString("modelo"),
            coordenada(rs, "latitud"),
            coordenada(rs, "longitud"),
            rs.getObject("ultima_actualizacion_ubicacion", OffsetDateTime.class)
    );

    public UnidadDisponibilidadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Double coordenada(ResultSet rs, String columna) throws SQLException {
        var valor = rs.getBigDecimal(columna);
        return valor == null ? null : valor.doubleValue();
    }

    public List<Unidad> listarDisponibles() {
        String sql = "SELECT " + CAMPOS
                + " FROM public.unidades_disponibles ORDER BY id";
        return jdbc.query(sql, MAPPER);
    }

    public Optional<Unidad> bloquearUnidad(long id) {
        String sql = "SELECT " + CAMPOS
                + " FROM public.unidades WHERE id = ? FOR UPDATE";

        return jdbc.query(sql, MAPPER, id)
                .stream()
                .findFirst();
    }
}