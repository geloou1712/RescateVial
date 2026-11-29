package com.example.rescatevial.services;

import com.example.rescatevial.dto.CrearTipoIncidenteDTO;
import com.example.rescatevial.models.TipoIncidente;
import com.example.rescatevial.repositories.TipoIncidenteRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TipoIncidenteService {
    private final TipoIncidenteRepository tipos;
    public TipoIncidenteService(TipoIncidenteRepository tipos) { this.tipos = tipos; }
    public List<TipoIncidente> listar() { return tipos.listarActivos(); }
    public TipoIncidente buscarPorId(long id) {
        return tipos.buscarActivo(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "El tipo de incidente no existe o está inactivo"));
    }
    public TipoIncidente crear(CrearTipoIncidenteDTO datos) { return tipos.crear(datos); }
}
