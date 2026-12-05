package com.example.rescatevial.models;

import java.time.OffsetDateTime;

public record Unidad(
        Long id,
        String nombre,
        String codigoUnidad,
        Long tipoUnidadId,
        Long servicioApoyoId,
        String estado,
        Integer capacidad,
        String placas,
        String marca,
        String modelo,
        Double latitud,
        Double longitud,
        OffsetDateTime ultimaActualizacionUbicacion
) {
}