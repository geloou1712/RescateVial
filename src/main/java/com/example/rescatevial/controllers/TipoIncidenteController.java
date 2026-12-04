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
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tipos-incidente")
@RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
public class TipoIncidenteController {
    private final TipoIncidenteService servicio;
    public TipoIncidenteController(TipoIncidenteService servicio) { this.servicio = servicio; }
    @GetMapping
    public List<TipoIncidente> listar() { return servicio.listar(); }
    @GetMapping("/{id}")
    public TipoIncidente buscarPorId(@PathVariable long id) { return servicio.buscarPorId(id); }
    @PostMapping
    @RequiereRol("ADMINISTRADOR")
    public ResponseEntity<TipoIncidente> crear(@Valid @RequestBody CrearTipoIncidenteDTO datos,
            @RequestAttribute("usuario") UsuarioToken usuario) {
        TipoIncidente tipo = servicio.crear(datos, usuario);
        return ResponseEntity.created(URI.create("/api/tipos-incidente/" + tipo.id())).body(tipo);
    }
}
