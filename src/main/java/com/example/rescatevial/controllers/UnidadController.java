package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.CrearUnidadDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Unidad;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.UnidadService;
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
@RequestMapping("/api/unidades")
public class UnidadController {

    private final UnidadService servicio;

    public UnidadController(UnidadService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    @RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
    public List<Unidad> listar() {
        return servicio.listar();
    }

    @GetMapping("/{id}")
    @RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
    public ResponseEntity<Unidad> buscarPorId(@PathVariable long id) {
        return servicio.buscarPorId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<Unidad> crear(
            @Valid @RequestBody CrearUnidadDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario
    ) {
        Unidad nueva = servicio.crear(datos, usuario);
        return ResponseEntity.status(HttpStatus.CREATED).body(nueva);
    }

    @PutMapping("/{id}")
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<Unidad> actualizar(
            @PathVariable long id,
            @Valid @RequestBody CrearUnidadDTO datos,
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
        if (servicio.cambiarEstado(id, "FUERA_DE_SERVICIO", usuario).isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.noContent().build();
    }
}
