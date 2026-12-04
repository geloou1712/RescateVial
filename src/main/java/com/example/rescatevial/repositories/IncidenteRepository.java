package com.example.rescatevial.repositories;
import com.example.rescatevial.dto.CrearIncidenteDTO;
import com.example.rescatevial.dto.EditarIncidenteDTO;
import com.example.rescatevial.models.Incidente;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
@Repository
public class IncidenteRepository {
    private final JdbcTemplate jdbc;
    public IncidenteRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String CAMPOS = "id, descripcion, latitud, longitud, prioridad, estado, usuario_id, tipo_incidente_id, fecha_hora_reporte, motivo_cancelacion";
    private static final String SELECT = "SELECT " + CAMPOS + " FROM public.incidentes";
    private static final RowMapper<Incidente> MAPPER = (rs, fila) -> new Incidente(
        rs.getLong("id"), rs.getString("descripcion"), rs.getDouble("latitud"), rs.getDouble("longitud"),
        rs.getString("prioridad"), rs.getString("estado"), rs.getLong("usuario_id"), rs.getLong("tipo_incidente_id"),
        rs.getObject("fecha_hora_reporte", OffsetDateTime.class), rs.getString("motivo_cancelacion"));
    public Incidente crear(CrearIncidenteDTO datos, long usuarioId) {
        return jdbc.queryForObject("""
            INSERT INTO public.incidentes
                (descripcion, latitud, longitud, usuario_id, tipo_incidente_id, estado, prioridad, fecha_hora_reporte)
            VALUES (?, ?, ?, ?, ?, 'PENDIENTE', NULL, CURRENT_TIMESTAMP)
            RETURNING
            """ + CAMPOS, MAPPER, datos.descripcion().strip(), datos.latitud(), datos.longitud(), usuarioId, datos.tipoIncidenteId());
    }
    public Incidente editar(long id, EditarIncidenteDTO datos) {
        // Lista explícita: conserva prioridad, estado, identidad y fecha del reporte.
        return jdbc.queryForObject("""
            UPDATE public.incidentes
            SET descripcion = ?, latitud = ?, longitud = ?, tipo_incidente_id = ?
            WHERE id = ? RETURNING
            """ + CAMPOS, MAPPER, datos.descripcion().strip(), datos.latitud(), datos.longitud(), datos.tipoIncidenteId(), id);
    }

    public boolean tipoActivo(long id) {
        // Evita eliminar o desactivar el tipo entre validación e INSERT.
        return !jdbc.queryForList("SELECT id FROM public.tipos_incidente WHERE id = ? AND activo = TRUE FOR SHARE", Long.class, id).isEmpty();
    }
    public boolean ciudadanoActivo(long id) {
        return !jdbc.queryForList("""
            SELECT u.id FROM public.usuarios u JOIN public.roles r ON r.id_rol = u.id_rol
            WHERE u.id = ? AND u.estado = 'ACTIVO' AND r.nombre_rol = 'CIUDADANO' AND r.estado = 'ACTIVO'
            FOR SHARE OF u, r
            """, Long.class, id).isEmpty();
    }
    public List<Incidente> listar() { return jdbc.query(SELECT + " ORDER BY fecha_hora_reporte, id", MAPPER); }
    public List<Incidente> listarPropios(long usuarioId) {
        return jdbc.query(SELECT + " WHERE usuario_id = ? ORDER BY fecha_hora_reporte, id", MAPPER, usuarioId);
    }
    public List<Incidente> listarPendientes() {
        return jdbc.query(SELECT + " WHERE estado = 'PENDIENTE' ORDER BY fecha_hora_reporte, id", MAPPER);
    }
    public Optional<Incidente> buscarPorId(long id) {
        return jdbc.query(SELECT + " WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    public boolean operadorActivo(long id) {
        return !jdbc.queryForList("""
            SELECT u.id FROM public.usuarios u JOIN public.roles r ON r.id_rol = u.id_rol
            WHERE u.id = ? AND u.estado = 'ACTIVO' AND r.nombre_rol = 'OPERADOR' AND r.estado = 'ACTIVO'
            FOR SHARE OF u, r
            """, Long.class, id).isEmpty();
    }

    public Optional<Incidente> buscarPorIdParaActualizar(long id) {
        // Compartido con el cierre/transiciones: conserva el estado hasta terminar la transacción.
        return jdbc.query(SELECT + " WHERE id = ? FOR UPDATE", MAPPER, id).stream().findFirst();
    }

    public Incidente actualizarPrioridad(long id, String prioridad) {
        return jdbc.queryForObject("UPDATE public.incidentes SET prioridad = ? WHERE id = ? RETURNING " + CAMPOS,
                MAPPER, prioridad, id);
    }

    public boolean tieneAsignacionesActivas(long incidenteId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM public.asignaciones
                WHERE incidente_id = ? AND estado IN ('ASIGNADA', 'EN_ATENCION'))
            """, Boolean.class, incidenteId));
    }

    public boolean tieneAsignacionFinalizada(long incidenteId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM public.asignaciones
                WHERE incidente_id = ? AND estado = 'FINALIZADA')
            """, Boolean.class, incidenteId));
    }

    public Incidente actualizarEstado(long id, String estado, String motivoCancelacion) {
        return jdbc.queryForObject("UPDATE public.incidentes SET estado = ?, motivo_cancelacion = ? WHERE id = ? RETURNING " + CAMPOS,
                MAPPER, estado, motivoCancelacion, id);
    }
}
