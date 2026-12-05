package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.CrearServicioApoyoDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.ServicioApoyo;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.ServicioApoyoService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/servicios-apoyo")
public class ServicioApoyoController {

    private final ServicioApoyoService servicio;

    public ServicioApoyoController(ServicioApoyoService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
    public List<ServicioApoyo> listar() {
        return servicio.listar();
    }

    @GetMapping("/{id}")
    @RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
    public ResponseEntity<ServicioApoyo> buscarPorId(@PathVariable long id) {
        return servicio.buscarPorId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<ServicioApoyo> crear(
            @Valid @RequestBody CrearServicioApoyoDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario
    ) {
        ServicioApoyo nuevo = servicio.crear(datos, usuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(nuevo);
    }

    @PutMapping("/{id}")
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<ServicioApoyo> actualizar(
            @PathVariable long id,
            @Valid @RequestBody CrearServicioApoyoDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario
    ) {
        return servicio.actualizar(id, datos, usuario)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<Void> desactivar(
            @PathVariable long id,
            @RequestAttribute("usuario") UsuarioToken usuario
    ) {
        if (!servicio.desactivar(id, usuario)) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.noContent().build();
    }
}
