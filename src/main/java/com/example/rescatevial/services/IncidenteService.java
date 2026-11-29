package com.example.rescatevial.services;
import com.example.rescatevial.dto.CrearIncidenteDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Incidente;
import com.example.rescatevial.repositories.IncidenteRepository;
import com.example.rescatevial.structures.ColaIncidentesPendientes;
import java.util.List;
import java.util.Optional;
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
    public Incidente detalle(long id, UsuarioToken usuario) {
        Incidente incidente = buscarPorId(id).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "El incidente no existe"));
        if ("CIUDADANO".equals(usuario.role()) && incidente.usuarioId() != usuario.id()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para consultar este incidente");
        }
        return incidente;
    }
}
