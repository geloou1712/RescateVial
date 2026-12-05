package com.example.rescatevial.controllers;

import com.example.rescatevial.models.TipoUnidad;
import com.example.rescatevial.repositories.TipoUnidadRepository;
import com.example.rescatevial.security.RequiereRol;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tipos-unidad")
@RequiereRol({"CIUDADANO", "OPERADOR", "ADMINISTRADOR"})
public class TipoUnidadController {

    private final TipoUnidadRepository tipos;

    public TipoUnidadController(TipoUnidadRepository tipos) {
        this.tipos = tipos;
    }

    @GetMapping
    public List<TipoUnidad> listar() {
        return tipos.listarActivos();
    }
}
