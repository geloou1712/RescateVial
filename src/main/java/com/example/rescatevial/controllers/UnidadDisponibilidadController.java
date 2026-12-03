package com.example.rescatevial.controllers;

import com.example.rescatevial.dto.UsuarioToken;
import com.example.rescatevial.models.Unidad;
import com.example.rescatevial.security.RequiereRol;
import com.example.rescatevial.services.AsignacionService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/unidades")
@RequiereRol({"OPERADOR", "ADMINISTRADOR"})
public class UnidadDisponibilidadController {
    private final AsignacionService servicio;
    public UnidadDisponibilidadController(AsignacionService servicio) { this.servicio = servicio; }
    @GetMapping("/disponibles")
    public List<Unidad> listar(@RequestAttribute("usuario") UsuarioToken usuario) {
        return servicio.listarDisponibles(usuario);
    }
}
