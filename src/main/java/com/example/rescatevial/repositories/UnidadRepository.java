package com.example.rescatevial.repositories;

import com.example.rescatevial.dto.CrearUnidadDTO;
import com.example.rescatevial.models.Unidad;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UnidadRepository {

    private final JdbcTemplate jdbc;

    public UnidadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Unidad> listar() {
        String sql = "SELECT " + UnidadDisponibilidadRepository.CAMPOS
                + " FROM public.unidades ORDER BY id";
        return jdbc.query(sql, UnidadDisponibilidadRepository.MAPPER);
    }

    public Optional<Unidad> buscarPorId(long id) {
        String sql = "SELECT " + UnidadDisponibilidadRepository.CAMPOS
                + " FROM public.unidades WHERE id = ?";
        return jdbc.query(sql, UnidadDisponibilidadRepository.MAPPER, id)
                .stream()
                .findFirst();
    }

    public Unidad crear(CrearUnidadDTO datos) {
        String sql = """
                INSERT INTO public.unidades (
                    nombre, codigo_unidad, tipo_unidad_id, servicio_apoyo_id,
                    estado, capacidad, placas, marca, modelo, latitud, longitud
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING
                    id, nombre, codigo_unidad, tipo_unidad_id, servicio_apoyo_id,
                    estado, capacidad, placas, marca, modelo, latitud, longitud,
                    ultima_actualizacion_ubicacion
                """;

        return jdbc.queryForObject(
                sql,
                UnidadDisponibilidadRepository.MAPPER,
                datos.nombre(),
                datos.codigoUnidad(),
                datos.tipoUnidadId(),
                datos.servicioApoyoId(),
                datos.estado(),
                datos.capacidad(),
                datos.placas(),
                datos.marca(),
                datos.modelo(),
                datos.latitud(),
                datos.longitud()
        );
    }

    public Optional<Unidad> actualizar(long id, CrearUnidadDTO datos) {
        String sql = """
                UPDATE public.unidades
                SET nombre = ?, codigo_unidad = ?, tipo_unidad_id = ?,
                    servicio_apoyo_id = ?, estado = ?, capacidad = ?,
                    placas = ?, marca = ?, modelo = ?, latitud = ?, longitud = ?
                WHERE id = ?
                RETURNING
                    id, nombre, codigo_unidad, tipo_unidad_id, servicio_apoyo_id,
                    estado, capacidad, placas, marca, modelo, latitud, longitud,
                    ultima_actualizacion_ubicacion
                """;

        return jdbc.query(
                sql,
                UnidadDisponibilidadRepository.MAPPER,
                datos.nombre(),
                datos.codigoUnidad(),
                datos.tipoUnidadId(),
                datos.servicioApoyoId(),
                datos.estado(),
                datos.capacidad(),
                datos.placas(),
                datos.marca(),
                datos.modelo(),
                datos.latitud(),
                datos.longitud(),
                id
        ).stream().findFirst();
    }

    public boolean cambiarEstado(long id, String estado) {
        return jdbc.update(
                "UPDATE public.unidades SET estado = ? WHERE id = ?",
                estado,
                id
        ) > 0;
    }
}