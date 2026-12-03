package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.CrearAsignacionDTO;
import com.example.rescatevial.dto.ActualizarEstadoAsignacionDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Asignacion;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.AsignacionService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/asignaciones")
@RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
public class AsignacionController {
    private final AsignacionService servicio;
    public AsignacionController(AsignacionService servicio) { this.servicio = servicio; }
    @GetMapping
    public List<Asignacion> listar(@RequestParam(required = false) Long incidenteId,
            @RequestAttribute("usuario") UsuarioToken usuario) { return servicio.listar(incidenteId, usuario); }
    @GetMapping("/{id}")
    public Asignacion buscarPorId(@PathVariable long id, @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.buscarPorId(id, usuario);
    }

    @PutMapping("/{id}/estado")
    @RequiereRol("OPERADOR")
    public Asignacion actualizarEstado(@PathVariable long id,
            @Valid @RequestBody ActualizarEstadoAsignacionDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.actualizarEstado(id, datos, usuario);
    }

    @PostMapping
    @RequiereRol("OPERADOR")
    public ResponseEntity<Asignacion> crear(@Valid @RequestBody CrearAsignacionDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        Asignacion asignacion = servicio.crear(datos, usuario);
        return ResponseEntity.created(URI.create("/api/asignaciones/" + asignacion.id())).body(asignacion);
    }
}
