package com.example.rescatevial.services;

import com.example.rescatevial.dto.CrearTipoIncidenteDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.TipoIncidente;
import com.example.rescatevial.repositories.TipoIncidenteRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TipoIncidenteService {

    private final TipoIncidenteRepository tipos;
    private final CuentaActivaService cuentas;

    public TipoIncidenteService(
            TipoIncidenteRepository tipos,
            CuentaActivaService cuentas
    ) {
        this.tipos = tipos;
        this.cuentas = cuentas;
    }

    public List<TipoIncidente> listar() {
        return tipos.listarActivos();
    }

    public TipoIncidente buscarPorId(long id) {
        return tipos.buscarActivo(id).orElseThrow(() ->
                new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "El tipo de incidente no existe o está inactivo"
                )
        );
    }

    @Transactional
    public TipoIncidente crear(
            CrearTipoIncidenteDTO datos,
            UsuarioToken usuario
    ) {
        cuentas.validar(usuario, "ADMINISTRADOR");
        return tipos.crear(datos);
    }

    @Transactional
    public Optional<TipoIncidente> actualizar(
            long id,
            CrearTipoIncidenteDTO datos,
            UsuarioToken usuario
    ) {
        cuentas.validar(usuario, "ADMINISTRADOR");
        return tipos.actualizar(id, datos);
    }

    @Transactional
    public boolean desactivar(long id, UsuarioToken usuario) {
        cuentas.validar(usuario, "ADMINISTRADOR");
        return tipos.desactivar(id);
    }
}