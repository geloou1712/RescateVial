package com.example.rescatevial.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ActualizarEstadoAsignacionDTO(
        @NotNull(message = "El estado debe ser EN_ATENCION, FINALIZADA o CANCELADA")
        @Pattern(regexp = "EN_ATENCION|FINALIZADA|CANCELADA",
                message = "El estado debe ser EN_ATENCION, FINALIZADA o CANCELADA") String estado,
        String motivoCancelacion
) {}
