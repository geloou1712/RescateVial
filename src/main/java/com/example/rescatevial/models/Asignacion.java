package com.example.rescatevial.models;

import java.time.OffsetDateTime;

public record Asignacion(Long id, Long incidenteId, Long unidadId,
        OffsetDateTime fechaHoraAsignacion, String estado, Long operadorId, String motivoCancelacion) {}
