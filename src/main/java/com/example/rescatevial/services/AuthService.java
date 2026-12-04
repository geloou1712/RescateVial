package com.example.rescatevial.services;
import com.example.rescatevial.dto.LoginRequest;
import com.example.rescatevial.dto.LoginResponse;
import com.example.rescatevial.dto.RegistroRequest;
import com.example.rescatevial.dto.UsuarioResponse;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.repositories.CuentaRepository;
import com.example.rescatevial.models.Usuario;
import com.example.rescatevial.repositories.UsuarioRepository;
import com.example.rescatevial.security.Roles;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@Service
public class AuthService {

    private final UsuarioRepository usuarios;
    private final JwtService jwt;
    private final CuentaRepository cuentas;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(UsuarioRepository usuarios, JwtService jwt, CuentaRepository cuentas) {
        this.usuarios = usuarios;
        this.jwt = jwt;
        this.cuentas = cuentas;
    }

    @Transactional
    public UsuarioResponse registrar(RegistroRequest request) {
        String nombre = request.name().trim();
        String correo = request.email().trim().toLowerCase(Locale.ROOT);
        String password = request.password();
        String rol = request.role() == null || request.role().isBlank()
                ? Roles.POR_DEFECTO
                : request.role().trim().toUpperCase(Locale.ROOT);

        if (!Roles.POR_DEFECTO.equals(rol)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El registro público solo permite cuentas de ciudadano");
        }
        if (!cuentas.bloquearRolActivo(Roles.POR_DEFECTO)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El rol CIUDADANO está inactivo o no existe");
        }
        if (usuarios.existeCorreo(correo)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese email");
        }

        Usuario nuevo = usuarios.crear(nombre, correo, encoder.encode(password), Roles.POR_DEFECTO);
        return UsuarioResponse.de(nuevo);
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        String correo = request.email().trim();
        String password = request.password();

        Usuario usuario = usuarios.buscarPorCorreo(correo)
                .filter(u -> encoder.matches(password, u.contrasenaHash()))
                .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED, "Email o password incorrectos"));

        if (!usuario.estado().equalsIgnoreCase("activo")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta está inactiva");
        }
        // Después de verificar la contraseña, revalida y bloquea la cuenta y
        // su rol actual antes de emitir un JWT. No modifica credenciales.
        validarCuenta(new UsuarioToken(usuario.id(), usuario.rol()));

        String rolPedido = request.role();
        if (rolPedido != null && !rolPedido.isBlank() && !rolPedido.trim().equalsIgnoreCase(usuario.rol())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Esta cuenta no tiene el rol " + rolPedido.trim());
        }

        return new LoginResponse(jwt.crearToken(usuario), UsuarioResponse.de(usuario));
    }

    @Transactional
    public UsuarioResponse yo(UsuarioToken usuario) {
        validarCuenta(usuario);
        return usuarios.buscarPorId(usuario.id())
                .map(UsuarioResponse::de)
                .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió"));
    }

    private void validarCuenta(UsuarioToken usuario) {
        if (!cuentas.cuentaActivaConRol(usuario.id(), usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta no está activa o su rol cambió");
        }
    }
}
