package com.example.rescatevial.repositories;

import com.example.rescatevial.models.Unidad;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class UnidadDisponibilidadRepository {
    private final JdbcTemplate jdbc;
    public UnidadDisponibilidadRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String CAMPOS = "id, nombre, estado, latitud, longitud, servicio_apoyo_id";
    private static final RowMapper<Unidad> MAPPER = (rs, fila) -> new Unidad(
            rs.getLong("id"), rs.getString("nombre"), rs.getString("estado"),
            coordenada(rs, "latitud"), coordenada(rs, "longitud"), rs.getLong("servicio_apoyo_id"));
    private static Double coordenada(ResultSet rs, String columna) throws SQLException {
        var valor = rs.getBigDecimal(columna);
        return valor == null ? null : valor.doubleValue();
    }
    public List<Unidad> listarDisponibles() {
        return jdbc.query("SELECT " + CAMPOS + " FROM public.unidades_disponibles ORDER BY id", MAPPER);
    }
    public Optional<Unidad> bloquearUnidad(long id) {
        return jdbc.query("SELECT " + CAMPOS + " FROM public.unidades WHERE id = ? FOR UPDATE", MAPPER, id).stream().findFirst();
    }
}
