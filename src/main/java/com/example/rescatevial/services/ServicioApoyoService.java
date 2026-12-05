package com.example.rescatevial.services;

import com.example.rescatevial.dto.CrearServicioApoyoDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.ServicioApoyo;
import com.example.rescatevial.repositories.ServicioApoyoRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ServicioApoyoService {

    private final ServicioApoyoRepository servicios;
    private final CuentaActivaService cuentas;

    public ServicioApoyoService(
            ServicioApoyoRepository servicios,
            CuentaActivaService cuentas
    ) {
        this.servicios = servicios;
        this.cuentas = cuentas;
    }

    public List<ServicioApoyo> listar() {
        return servicios.listar();
    }

    public Optional<ServicioApoyo> buscarPorId(long id) {
        return servicios.buscarPorId(id);
    }

    @Transactional
    public ServicioApoyo crear(CrearServicioApoyoDTO datos, UsuarioToken usuario) {
        cuentas.validar(usuario);
        validarCoordenadas(datos);
        return servicios.crear(datos);
    }

    @Transactional
    public Optional<ServicioApoyo> actualizar(
            long id,
            CrearServicioApoyoDTO datos,
            UsuarioToken usuario
    ) {
        cuentas.validar(usuario);
        validarCoordenadas(datos);
        return servicios.actualizar(id, datos);
    }

    @Transactional
    public boolean desactivar(long id, UsuarioToken usuario) {
        cuentas.validar(usuario);
        return servicios.cambiarActivo(id, false);
    }

    private static void validarCoordenadas(CrearServicioApoyoDTO datos) {
        if ((datos.latitud() == null) != (datos.longitud() == null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Latitud y longitud deben enviarse juntas"
            );
        }
    }
}
