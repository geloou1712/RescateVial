package com.example.rescatevial.services;
import com.example.rescatevial.dto.CrearIncidenteDTO;
import com.example.rescatevial.dto.EditarIncidenteDTO;
import com.example.rescatevial.dto.ActualizarPrioridadDTO;
import com.example.rescatevial.dto.ActualizarEstadoIncidenteDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Incidente;
import com.example.rescatevial.repositories.IncidenteRepository;
import com.example.rescatevial.structures.ColaIncidentesPendientes;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
@Service
public class IncidenteService {
    private final IncidenteRepository incidentes;
    public IncidenteService(IncidenteRepository incidentes) { this.incidentes = incidentes; }
    @Transactional
    public Incidente crear(CrearIncidenteDTO datos, UsuarioToken usuario) {
        if (!"CIUDADANO".equals(usuario.role()) || !incidentes.ciudadanoActivo(usuario.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere una cuenta ciudadana activa para reportar");
        }
        if (!incidentes.tipoActivo(datos.tipoIncidenteId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El tipo de incidente no existe o está inactivo");
        }
        return incidentes.crear(datos, usuario.id());
    }
    @Transactional
    public Incidente editar(long id, EditarIncidenteDTO datos, UsuarioToken usuario) {
        if (!"CIUDADANO".equals(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        if (!incidentes.ciudadanoActivo(usuario.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió");
        }
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ID del incidente debe ser positivo");
        }
        // Releer bajo el mismo bloqueo de prioridad, asignaciones y cierre.
        Incidente actual = incidentes.buscarPorIdParaActualizar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if (actual.usuarioId() != usuario.id()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para editar este incidente");
        }
        if (!"PENDIENTE".equals(actual.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se pueden editar incidentes PENDIENTE");
        }
        if (!incidentes.tipoActivo(datos.tipoIncidenteId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El tipo de incidente no existe o está inactivo");
        }
        return incidentes.editar(id, datos);
    }

    public List<Incidente> listar(UsuarioToken usuario) {
        return "CIUDADANO".equals(usuario.role()) ? incidentes.listarPropios(usuario.id()) : incidentes.listar();
    }
    public List<Incidente> listarPendientes() {
        // La cola se reconstruye desde PostgreSQL para no conservar datos desactualizados.
        var cola = new ColaIncidentesPendientes();
        incidentes.listarPendientes().forEach(cola::encolar);
        return cola.aLista();
    }
    public Optional<Incidente> buscarPorId(long id) { return incidentes.buscarPorId(id); }

    @Transactional
    public Incidente actualizarPrioridad(long id, ActualizarPrioridadDTO datos, UsuarioToken usuario) {
        if (!"OPERADOR".equals(usuario.role()) || !incidentes.operadorActivo(usuario.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Se requiere una cuenta operadora activa para modificar la prioridad");
        }
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ID del incidente debe ser positivo");
        }
        Incidente incidente = incidentes.buscarPorIdParaActualizar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if (!"PENDIENTE".equals(incidente.estado()) && !"EN_ATENCION".equals(incidente.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La prioridad solo puede modificarse en incidentes PENDIENTE o EN_ATENCION");
        }
        return incidentes.actualizarPrioridad(id, datos.prioridad());
    }

    @Transactional
    public Incidente actualizarEstado(long id, ActualizarEstadoIncidenteDTO datos, UsuarioToken usuario) {
        if (!"OPERADOR".equals(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        if (!incidentes.operadorActivo(usuario.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió");
        }
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ID del incidente debe ser positivo");
        }
        boolean cancelar = "CANCELADO".equals(datos.estado());
        if (cancelar && (datos.motivoCancelacion() == null || datos.motivoCancelacion().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo de cancelación es obligatorio");
        }
        if (!cancelar && datos.motivoCancelacion() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo de cancelación solo se permite al cancelar");
        }
        // Orden compartido con creación y cambios de asignación: cuenta y luego
        // incidente. Consultar las asignaciones solo después de adquirir el bloqueo.
        Incidente actual = incidentes.buscarPorIdParaActualizar(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if (!Set.of("PENDIENTE", "EN_ATENCION").contains(actual.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El incidente ya está cerrado");
        }
        if (incidentes.tieneAsignacionesActivas(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hay asignaciones activas; no se puede cerrar el incidente");
        }
        if (!cancelar && !incidentes.tieneAsignacionFinalizada(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Debe existir al menos una atención finalizada");
        }
        return incidentes.actualizarEstado(id, datos.estado(), cancelar ? datos.motivoCancelacion().strip() : null);
    }

    public Incidente detalle(long id, UsuarioToken usuario) {
        Incidente incidente = buscarPorId(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if ("CIUDADANO".equals(usuario.role()) && incidente.usuarioId() != usuario.id()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para consultar este incidente");
        }
        return incidente;
    }
}
