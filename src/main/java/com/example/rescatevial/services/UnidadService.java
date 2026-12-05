package com.example.rescatevial.services;

import com.example.rescatevial.dto.CrearUnidadDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Unidad;
import com.example.rescatevial.repositories.UnidadRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UnidadService {

    private final UnidadRepository unidades;
    private final CuentaActivaService cuentas;

    public UnidadService(UnidadRepository unidades, CuentaActivaService cuentas) {
        this.unidades = unidades;
        this.cuentas = cuentas;
    }

    public List<Unidad> listar() {
        return unidades.listar();
    }

    public Optional<Unidad> buscarPorId(long id) {
        return unidades.buscarPorId(id);
    }

    @Transactional
    public Unidad crear(CrearUnidadDTO datos, UsuarioToken usuario) {
        cuentas.validar(usuario);
        validarCoordenadas(datos);
        return unidades.crear(datos);
    }

    @Transactional
    public Optional<Unidad> actualizar(long id, CrearUnidadDTO datos, UsuarioToken usuario) {
        cuentas.validar(usuario);
        validarCoordenadas(datos);
        return unidades.actualizar(id, datos);
    }

    @Transactional
    public Optional<Unidad> cambiarEstado(long id, String estado, UsuarioToken usuario) {
        cuentas.validar(usuario);

        if (!"OPERATIVA".equals(estado) && !"FUERA_DE_SERVICIO".equals(estado)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El estado debe ser OPERATIVA o FUERA_DE_SERVICIO"
            );
        }

        if (!unidades.cambiarEstado(id, estado)) {
            return Optional.empty();
        }

        return unidades.buscarPorId(id);
    }

    private static void validarCoordenadas(CrearUnidadDTO datos) {
        if ((datos.latitud() == null) != (datos.longitud() == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Latitud y longitud deben enviarse juntas"
            );
        }
    }
}