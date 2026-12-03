package com.example.rescatevial.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record ActualizarPrioridadDTO(
        @NotNull(message = "La prioridad debe ser BAJA, MEDIA o ALTA")
        @Pattern(regexp = "BAJA|MEDIA|ALTA", message = "La prioridad debe ser BAJA, MEDIA o ALTA")
        String prioridad
) {}
