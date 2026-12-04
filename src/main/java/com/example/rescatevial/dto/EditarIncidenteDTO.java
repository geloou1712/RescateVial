package com.example.rescatevial.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record EditarIncidenteDTO(
        @NotBlank(message = "La descripción es obligatoria") String descripcion,
        @NotNull(message = "La latitud es obligatoria")
        @DecimalMin(value = "-90", message = "La latitud debe estar entre -90 y 90")
        @DecimalMax(value = "90", message = "La latitud debe estar entre -90 y 90") BigDecimal latitud,
        @NotNull(message = "La longitud es obligatoria")
        @DecimalMin(value = "-180", message = "La longitud debe estar entre -180 y 180")
        @DecimalMax(value = "180", message = "La longitud debe estar entre -180 y 180") BigDecimal longitud,
        @NotNull(message = "El tipo de incidente es obligatorio")
        @Positive(message = "El ID del tipo debe ser positivo") Long tipoIncidenteId
) {}
