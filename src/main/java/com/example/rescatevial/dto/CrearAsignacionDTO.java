package com.example.rescatevial.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CrearAsignacionDTO(
        @NotNull(message = "El ID del incidente es obligatorio")
        @Positive(message = "El ID del incidente debe ser positivo") Long incidenteId,
        @NotNull(message = "El ID de la unidad es obligatorio")
        @Positive(message = "El ID de la unidad debe ser positivo") Long unidadId
) {}
