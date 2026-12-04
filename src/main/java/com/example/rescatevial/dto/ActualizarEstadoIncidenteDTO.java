package com.example.rescatevial.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ActualizarEstadoIncidenteDTO(
        @NotNull(message = "El estado debe ser FINALIZADO o CANCELADO")
        @Pattern(regexp = "FINALIZADO|CANCELADO",
                message = "El estado debe ser FINALIZADO o CANCELADO") String estado,
        String motivoCancelacion
) {}
