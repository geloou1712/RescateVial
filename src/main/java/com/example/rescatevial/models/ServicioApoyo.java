package com.example.rescatevial.models;

public record ServicioApoyo(
        Long id,
        String nombre,
        String descripcion,
        String telefono,
        String tipoServicio,
        String direccion,
        Double latitud,
        Double longitud,
        Integer capacidadAtencion,
        Boolean activo
) {
}