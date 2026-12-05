package com.example.rescatevial.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CrearServicioApoyoDTO(
        @NotBlank
        @Size(max = 100)
        String nombre,

        @NotBlank
        String descripcion,

        @NotBlank
        @Size(max = 20)
        String telefono,

        @Size(max = 50)
        String tipoServicio,

        String direccion,

        @DecimalMin("-90.0")
        @DecimalMax("90.0")
        Double latitud,

        @DecimalMin("-180.0")
        @DecimalMax("180.0")
        Double longitud,

        @Positive
        Integer capacidadAtencion,

        Boolean activo
) {
}