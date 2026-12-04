package com.example.rescatevial.services;

import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.repositories.CuentaRepository;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CuentaActivaService {
    private final CuentaRepository cuentas;
    public CuentaActivaService(CuentaRepository cuentas) { this.cuentas = cuentas; }

    public void validar(UsuarioToken usuario, String... rolesPermitidos) {
        if (rolesPermitidos.length > 0 && !Arrays.asList(rolesPermitidos).contains(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        if (!cuentas.cuentaActivaConRol(usuario.id(), usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió");
        }
    }
}
