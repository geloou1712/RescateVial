package com.example.rescatevial.repositories;

import com.example.rescatevial.models.Asignacion;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class AsignacionRepository {
    private final JdbcTemplate jdbc;
    public AsignacionRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String CAMPOS = "a.id, a.incidente_id, a.unidad_id, a.fecha_hora_asignacion, a.estado, a.operador_id, a.motivo_cancelacion";
    private static final String SELECT = "SELECT " + CAMPOS + " FROM public.asignaciones a";
    private static final RowMapper<Asignacion> MAPPER = (rs, fila) -> new Asignacion(
            rs.getLong("id"), rs.getLong("incidente_id"), rs.getLong("unidad_id"),
            rs.getObject("fecha_hora_asignacion", OffsetDateTime.class), rs.getString("estado"),
            rs.getLong("operador_id"), rs.getString("motivo_cancelacion"));
    public boolean cuentaActivaConRol(long id, String rol) {
        return !jdbc.queryForList("""
                SELECT u.id FROM public.usuarios u JOIN public.roles r ON r.id_rol = u.id_rol
                WHERE u.id = ? AND u.estado = 'ACTIVO' AND r.nombre_rol = ? AND r.estado = 'ACTIVO'
                FOR SHARE OF u, r
                """, Long.class, id, rol).isEmpty();
    }
    public boolean unidadOcupada(long unidadId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM public.asignaciones
                    WHERE unidad_id = ? AND estado IN ('ASIGNADA', 'EN_ATENCION'))
                """, Boolean.class, unidadId));
    }
    public Asignacion crear(long incidenteId, long unidadId, long operadorId) {
        return jdbc.queryForObject("""
                INSERT INTO public.asignaciones AS a
                    (incidente_id, unidad_id, operador_id, fecha_hora_asignacion, estado)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP, 'ASIGNADA') RETURNING
                """ + CAMPOS, MAPPER, incidenteId, unidadId, operadorId);
    }
    public List<Asignacion> listar() {
        return jdbc.query(SELECT + " ORDER BY a.fecha_hora_asignacion, a.id", MAPPER);
    }
    public List<Asignacion> listarPorIncidente(long incidenteId) {
        return jdbc.query(SELECT + " WHERE a.incidente_id = ? ORDER BY a.fecha_hora_asignacion, a.id", MAPPER, incidenteId);
    }
    public List<Asignacion> listarPropias(long usuarioId) {
        return jdbc.query(SELECT + " JOIN public.incidentes i ON i.id = a.incidente_id WHERE i.usuario_id = ? ORDER BY a.fecha_hora_asignacion, a.id", MAPPER, usuarioId);
    }
    public Optional<Asignacion> buscarPorId(long id) {
        return jdbc.query(SELECT + " WHERE a.id = ?", MAPPER, id).stream().findFirst();
    }

    public Optional<Asignacion> buscarPorIdParaActualizar(long id) {
        return jdbc.query(SELECT + " WHERE a.id = ? FOR UPDATE", MAPPER, id).stream().findFirst();
    }

    public Asignacion actualizarEstado(long id, String estado, String motivoCancelacion) {
        return jdbc.queryForObject("UPDATE public.asignaciones AS a SET estado = ?, motivo_cancelacion = ? WHERE a.id = ? RETURNING " + CAMPOS,
                MAPPER, estado, motivoCancelacion, id);
    }
}
