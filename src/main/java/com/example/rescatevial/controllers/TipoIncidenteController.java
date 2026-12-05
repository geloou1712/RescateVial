package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.CrearTipoIncidenteDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.TipoIncidente;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.TipoIncidenteService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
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
@RequestMapping("/api/tipos-incidente")
@RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
public class TipoIncidenteController {

    private final TipoIncidenteService servicio;

    public TipoIncidenteController(TipoIncidenteService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public List<TipoIncidente> listar() {
        return servicio.listar();
    }

    @GetMapping("/{id}")
    public TipoIncidente buscarPorId(@PathVariable long id) {
        return servicio.buscarPorId(id);
    }

    @PostMapping
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<TipoIncidente> crear(
            @Valid @RequestBody CrearTipoIncidenteDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario
    ) {
        TipoIncidente tipo = servicio.crear(datos, usuario);
        return ResponseEntity
                .created(URI.create("/api/tipos-incidente/" + tipo.id()))
                .body(tipo);
    }

    @PutMapping("/{id}")
    @RequiereRol({"ADMINISTRADOR"})
    public ResponseEntity<TipoIncidente> actualizar(
            @PathVariable long id,
            @Valid @RequestBody CrearTipoIncidenteDTO datos,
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