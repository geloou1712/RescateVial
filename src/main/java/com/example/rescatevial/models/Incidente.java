package com.example.rescatevial.models;
import java.time.OffsetDateTime;
public record Incidente(Long id, String descripcion, double latitud, double longitud,
    String prioridad, String estado, Long usuarioId, Long tipoIncidenteId,
    OffsetDateTime fechaHoraReporte, String motivoCancelacion) {}
