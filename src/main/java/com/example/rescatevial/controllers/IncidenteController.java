package com.example.rescatevial.controllers;
import com.example.rescatevial.dto.CrearIncidenteDTO;
import com.example.rescatevial.dto.EditarIncidenteDTO;
import com.example.rescatevial.dto.ActualizarPrioridadDTO;
import com.example.rescatevial.dto.ActualizarEstadoIncidenteDTO;
import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Incidente;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.IncidenteService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/incidentes")
@RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
public class IncidenteController {
    private final IncidenteService servicio;
    public IncidenteController(IncidenteService servicio) { this.servicio = servicio; }
    @GetMapping
    public List<Incidente> listar(@RequestAttribute("usuario") UsuarioToken usuario) { return servicio.listar(usuario); }
    @GetMapping("/pendientes")
    @RequiereRol({"OPERADOR", "ADMINISTRADOR"})
    public List<Incidente> listarPendientes() { return servicio.listarPendientes(); }
    @GetMapping("/{id}")
    public Incidente buscarPorId(@PathVariable long id, @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.detalle(id, usuario);
    }

    @PutMapping("/{id}")
    @RequiereRol("CIUDADANO")
    public Incidente editar(@PathVariable long id, @Valid @RequestBody EditarIncidenteDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.editar(id, datos, usuario);
    }

    @PutMapping("/{id}/prioridad")
    @RequiereRol("OPERADOR")
    public Incidente actualizarPrioridad(@PathVariable long id,
            @Valid @RequestBody ActualizarPrioridadDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.actualizarPrioridad(id, datos, usuario);
    }

    @PutMapping("/{id}/estado")
    @RequiereRol("OPERADOR")
    public Incidente actualizarEstado(@PathVariable long id,
            @Valid @RequestBody ActualizarEstadoIncidenteDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.actualizarEstado(id, datos, usuario);
    }

    @PostMapping
    @RequiereRol("CIUDADANO")
    public ResponseEntity<Incidente> crear(@Valid @RequestBody CrearIncidenteDTO datos,
        @RequestAttribute("usuario") UsuarioToken usuario) {
        Incidente incidente = servicio.crear(datos, usuario);
        return ResponseEntity.created(URI.create("/api/incidentes/" + incidente.id())).body(incidente);
    }
}
