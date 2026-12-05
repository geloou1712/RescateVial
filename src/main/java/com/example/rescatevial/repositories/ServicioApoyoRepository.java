package com.example.rescatevial.repositories;

import com.example.rescatevial.dto.CrearServicioApoyoDTO;
import com.example.rescatevial.models.ServicioApoyo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ServicioApoyoRepository {

    private final JdbcTemplate jdbc;

    public ServicioApoyoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String CAMPOS = """
            id, nombre, descripcion, telefono, tipo_servicio, direccion,
            latitud, longitud, capacidad_atencion, activo
            """;

    private static final RowMapper<ServicioApoyo> MAPPER = (rs, fila) -> mapear(rs);

    private static ServicioApoyo mapear(ResultSet rs) throws SQLException {
        return new ServicioApoyo(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getString("descripcion"),
                rs.getString("telefono"),
                rs.getString("tipo_servicio"),
                rs.getString("direccion"),
                coordenada(rs, "latitud"),
                coordenada(rs, "longitud"),
                rs.getObject("capacidad_atencion", Integer.class),
                rs.getBoolean("activo")
        );
    }

    private static Double coordenada(ResultSet rs, String columna) throws SQLException {
        var valor = rs.getBigDecimal(columna);
        return valor == null ? null : valor.doubleValue();
    }

    public List<ServicioApoyo> listar() {
        return jdbc.query(
                "SELECT " + CAMPOS + " FROM public.servicios_apoyo ORDER BY id",
                MAPPER
        );
    }

    public Optional<ServicioApoyo> buscarPorId(long id) {
        return jdbc.query(
                "SELECT " + CAMPOS + " FROM public.servicios_apoyo WHERE id = ?",
                MAPPER,
                id
        ).stream().findFirst();
    }

    public ServicioApoyo crear(CrearServicioApoyoDTO datos) {
        String sql = """
                INSERT INTO public.servicios_apoyo (
                    nombre, descripcion, telefono, tipo_servicio, direccion,
                    latitud, longitud, capacidad_atencion, activo
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?, TRUE))
                RETURNING id, nombre, descripcion, telefono, tipo_servicio, direccion,
                          latitud, longitud, capacidad_atencion, activo
                """;

        return jdbc.queryForObject(
                sql,
                MAPPER,
                datos.nombre(),
                datos.descripcion(),
                datos.telefono(),
                datos.tipoServicio(),
                datos.direccion(),
                datos.latitud(),
                datos.longitud(),
                datos.capacidadAtencion(),
                datos.activo()
        );
    }

    public Optional<ServicioApoyo> actualizar(long id, CrearServicioApoyoDTO datos) {
        String sql = """
                UPDATE public.servicios_apoyo
                SET nombre = ?, descripcion = ?, telefono = ?, tipo_servicio = ?,
                    direccion = ?, latitud = ?, longitud = ?, capacidad_atencion = ?,
                    activo = COALESCE(?, activo)
                WHERE id = ?
                RETURNING id, nombre, descripcion, telefono, tipo_servicio, direccion,
                          latitud, longitud, capacidad_atencion, activo
                """;

        return jdbc.query(
                sql,
                MAPPER,
                datos.nombre(),
                datos.descripcion(),
                datos.telefono(),
                datos.tipoServicio(),
                datos.direccion(),
                datos.latitud(),
                datos.longitud(),
                datos.capacidadAtencion(),
                datos.activo(),
                id
        ).stream().findFirst();
    }

    public boolean cambiarActivo(long id, boolean activo) {
        return jdbc.update(
                "UPDATE public.servicios_apoyo SET activo = ? WHERE id = ?",
                activo,
                id
        ) > 0;
    }
}