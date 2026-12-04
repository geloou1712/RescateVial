package com.example.rescatevial.security;

import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.services.JwtService;
import com.example.rescatevial.services.CuentaActivaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private final JwtService jwt;
    private final CuentaActivaService cuentas;

    public AuthInterceptor(JwtService jwt, CuentaActivaService cuentas) { this.jwt = jwt; this.cuentas = cuentas; }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod()) || !(handler instanceof HandlerMethod metodo)) return true;
        UsuarioToken usuario = jwt.leerToken(request.getHeader("Authorization"));
        RequiereRol requiere = metodo.getMethodAnnotation(RequiereRol.class);
        if (requiere == null) requiere = metodo.getBeanType().getAnnotation(RequiereRol.class);
        if (requiere != null && !Arrays.asList(requiere.value()).contains(usuario.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción");
        }
        cuentas.validar(usuario);
        request.setAttribute("usuario", usuario);
        return true;
    }
}
