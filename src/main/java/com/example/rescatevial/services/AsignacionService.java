package com.example.rescatevial.services;

import com.example.rescatevial.dto.CrearAsignacionDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Asignacion;
import com.example.rescatevial.models.Incidente;
import com.example.rescatevial.models.Unidad;
import com.example.rescatevial.repositories.*;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AsignacionService {
    private final AsignacionRepository asignaciones;
    private final IncidenteRepository incidentes;
    private final UnidadDisponibilidadRepository unidades;
    public AsignacionService(AsignacionRepository asignaciones, IncidenteRepository incidentes,
            UnidadDisponibilidadRepository unidades) {
        this.asignaciones = asignaciones; this.incidentes = incidentes; this.unidades = unidades;
    }
    private void validarCuenta(UsuarioToken usuario) {
        if (!Set.of("CIUDADANO", "OPERADOR", "ADMINISTRADOR").contains(usuario.role())
                || !asignaciones.cuentaActivaConRol(usuario.id(), usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió");
        }
    }
    private void validarId(long id, String entidad) {
        if (id <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El ID " + entidad + " debe ser positivo");
    }
    private void validarPertenencia(Incidente incidente, UsuarioToken usuario) {
        if ("CIUDADANO".equals(usuario.role()) && incidente.usuarioId() != usuario.id()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para consultar las asignaciones de este incidente");
        }
    }
    @Transactional
    public List<Unidad> listarDisponibles(UsuarioToken usuario) {
        if (!Set.of("OPERADOR", "ADMINISTRADOR").contains(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        validarCuenta(usuario);
        return unidades.listarDisponibles();
    }
    @Transactional
    public List<Asignacion> listar(Long incidenteId, UsuarioToken usuario) {
        validarCuenta(usuario);
        if (incidenteId != null) {
            validarId(incidenteId, "del incidente");
            Incidente incidente = incidentes.buscarPorId(incidenteId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
            validarPertenencia(incidente, usuario);
            return asignaciones.listarPorIncidente(incidenteId);
        }
        return "CIUDADANO".equals(usuario.role()) ? asignaciones.listarPropias(usuario.id()) : asignaciones.listar();
    }
    @Transactional
    public Asignacion buscarPorId(long id, UsuarioToken usuario) {
        validarCuenta(usuario); validarId(id, "de la asignación");
        Asignacion asignacion = asignaciones.buscarPorId(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "La asignación no existe"));
        Incidente incidente = incidentes.buscarPorId(asignacion.incidenteId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        validarPertenencia(incidente, usuario);
        return asignacion;
    }
    @Transactional
    public Asignacion crear(CrearAsignacionDTO datos, UsuarioToken usuario) {
        if (!"OPERADOR".equals(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        validarCuenta(usuario);
        // Orden común con los triggers: cuenta, incidente, unidad.
        Incidente incidente = incidentes.buscarPorIdParaActualizar(datos.incidenteId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if (!Set.of("PENDIENTE", "EN_ATENCION").contains(incidente.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pueden asignar unidades a un incidente cerrado");
        }
        if (incidente.prioridad() == null || !Set.of("BAJA", "MEDIA", "ALTA").contains(incidente.prioridad())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El incidente debe tener prioridad antes de asignar unidades");
        }
        Unidad unidad = unidades.bloquearUnidad(datos.unidadId()).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "La unidad no existe"));
        if (!"OPERATIVA".equals(unidad.estado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La unidad está fuera de servicio");
        }
        if (asignaciones.unidadOcupada(unidad.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La unidad ya tiene una asignación activa");
        }
        try {
            // El trigger existente pasa el incidente a EN_ATENCION en esta misma transacción.
            return asignaciones.crear(incidente.id(), unidad.id(), usuario.id());
        } catch (DuplicateKeyException error) {
            Throwable causa = error.getMostSpecificCause();
            if (causa.getMessage() != null && causa.getMessage().contains("uq_unidad_asignacion_activa")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La unidad ya tiene una asignación activa");
            }
            throw error;
        }
    }
}
