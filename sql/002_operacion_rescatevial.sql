-- RescateVial / PostgreSQL. Ejecutar UNA VEZ después de sql/001_roles_usuarios.sql.
-- No ejecutar el archivo original de SQL Server sobre PostgreSQL.
-- No modifica ni elimina las cuentas o roles existentes.
BEGIN;

CREATE TABLE public.tipos_incidente (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL UNIQUE CHECK (btrim(nombre) <> ''),
    descripcion TEXT NOT NULL CHECK (btrim(descripcion) <> ''),
    activo BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE public.servicios_apoyo (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL CHECK (btrim(nombre) <> ''),
    descripcion TEXT NOT NULL CHECK (btrim(descripcion) <> ''),
    telefono VARCHAR(20) NOT NULL CHECK (btrim(telefono) <> ''),
    tipo_servicio VARCHAR(50),
    direccion TEXT,
    latitud NUMERIC(9,6) CHECK (latitud BETWEEN -90 AND 90),
    longitud NUMERIC(9,6) CHECK (longitud BETWEEN -180 AND 180),
    capacidad_atencion INTEGER CHECK (capacidad_atencion > 0),
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    CHECK ((latitud IS NULL) = (longitud IS NULL))
);

CREATE TABLE public.tipos_unidad (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL UNIQUE CHECK (btrim(nombre) <> ''),
    descripcion TEXT,
    activo BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE public.unidades (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL CHECK (btrim(nombre) <> ''),
    codigo_unidad VARCHAR(30) NOT NULL UNIQUE CHECK (btrim(codigo_unidad) <> ''),
    tipo_unidad_id BIGINT NOT NULL REFERENCES public.tipos_unidad(id),
    servicio_apoyo_id BIGINT NOT NULL REFERENCES public.servicios_apoyo(id),
    estado VARCHAR(25) NOT NULL DEFAULT 'OPERATIVA'
        CHECK (estado IN ('OPERATIVA', 'FUERA_DE_SERVICIO')),
    capacidad INTEGER CHECK (capacidad > 0),
    placas VARCHAR(20),
    marca VARCHAR(50),
    modelo VARCHAR(50),
    latitud NUMERIC(9,6) CHECK (latitud BETWEEN -90 AND 90),
    longitud NUMERIC(9,6) CHECK (longitud BETWEEN -180 AND 180),
    ultima_actualizacion_ubicacion TIMESTAMPTZ,
    CHECK ((latitud IS NULL) = (longitud IS NULL))
);
CREATE INDEX idx_unidades_tipo ON public.unidades(tipo_unidad_id);
CREATE INDEX idx_unidades_servicio ON public.unidades(servicio_apoyo_id);

CREATE TABLE public.incidentes (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES public.usuarios(id),
    tipo_incidente_id BIGINT NOT NULL REFERENCES public.tipos_incidente(id),
    descripcion TEXT NOT NULL CHECK (btrim(descripcion) <> ''),
    latitud NUMERIC(9,6) NOT NULL CHECK (latitud BETWEEN -90 AND 90),
    longitud NUMERIC(9,6) NOT NULL CHECK (longitud BETWEEN -180 AND 180),
    prioridad VARCHAR(10) CHECK (prioridad IN ('BAJA', 'MEDIA', 'ALTA')),
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE'
        CHECK (estado IN ('PENDIENTE', 'EN_ATENCION', 'FINALIZADO', 'CANCELADO')),
    fecha_hora_reporte TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    motivo_cancelacion TEXT,
    CHECK ((estado = 'CANCELADO' AND motivo_cancelacion IS NOT NULL AND btrim(motivo_cancelacion) <> '')
        OR (estado <> 'CANCELADO' AND motivo_cancelacion IS NULL))
);
CREATE INDEX idx_incidentes_usuario ON public.incidentes(usuario_id);
CREATE INDEX idx_incidentes_tipo ON public.incidentes(tipo_incidente_id);
CREATE INDEX idx_incidentes_pendientes ON public.incidentes(fecha_hora_reporte, id)
    WHERE estado = 'PENDIENTE';

-- Una fila por unidad: varias filas pueden pertenecer al mismo incidente.
CREATE TABLE public.asignaciones (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    incidente_id BIGINT NOT NULL REFERENCES public.incidentes(id),
    unidad_id BIGINT NOT NULL REFERENCES public.unidades(id),
    operador_id BIGINT NOT NULL REFERENCES public.usuarios(id),
    fecha_hora_asignacion TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    estado VARCHAR(20) NOT NULL DEFAULT 'ASIGNADA'
        CHECK (estado IN ('ASIGNADA', 'EN_ATENCION', 'FINALIZADA', 'CANCELADA')),
    motivo_cancelacion TEXT,
    CHECK ((estado = 'CANCELADA' AND motivo_cancelacion IS NOT NULL AND btrim(motivo_cancelacion) <> '')
        OR (estado <> 'CANCELADA' AND motivo_cancelacion IS NULL))
);
CREATE INDEX idx_asignaciones_incidente ON public.asignaciones(incidente_id);
CREATE INDEX idx_asignaciones_operador ON public.asignaciones(operador_id);
CREATE INDEX idx_asignaciones_unidad ON public.asignaciones(unidad_id);
-- También protege contra dos operadores asignando la misma unidad simultáneamente.
CREATE UNIQUE INDEX uq_unidad_asignacion_activa ON public.asignaciones(unidad_id)
    WHERE estado IN ('ASIGNADA', 'EN_ATENCION');

CREATE FUNCTION public.validar_asignacion() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE estado_incidente TEXT;
DECLARE estado_unidad TEXT;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF NEW.incidente_id IS DISTINCT FROM OLD.incidente_id
            OR NEW.unidad_id IS DISTINCT FROM OLD.unidad_id
            OR NEW.operador_id IS DISTINCT FROM OLD.operador_id
            OR NEW.fecha_hora_asignacion IS DISTINCT FROM OLD.fecha_hora_asignacion THEN
            RAISE EXCEPTION 'No se permite cambiar la identidad de una asignación; cancele y cree otra'
                USING ERRCODE = '23514';
        END IF;
        IF OLD.estado IN ('FINALIZADA', 'CANCELADA') THEN
            RAISE EXCEPTION 'Una asignación cerrada conserva su historial' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado IS DISTINCT FROM OLD.estado AND NOT (
            (OLD.estado = 'ASIGNADA' AND NEW.estado IN ('EN_ATENCION', 'CANCELADA')) OR
            (OLD.estado = 'EN_ATENCION' AND NEW.estado IN ('FINALIZADA', 'CANCELADA'))
        ) THEN
            RAISE EXCEPTION 'Transición de asignación no permitida' USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.estado <> 'ASIGNADA' THEN
        RAISE EXCEPTION 'La asignación debe comenzar ASIGNADA' USING ERRCODE = '23514';
    END IF;

    -- Bloqueo del incidente compartido con la operación de cierre.
    SELECT estado INTO estado_incidente FROM public.incidentes
        WHERE id = NEW.incidente_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'El incidente no existe' USING ERRCODE = '23503';
    END IF;
    IF estado_incidente IN ('FINALIZADO', 'CANCELADO') THEN
        RAISE EXCEPTION 'El incidente ya está cerrado' USING ERRCODE = '23514';
    END IF;

    IF TG_OP = 'INSERT' THEN
        PERFORM 1 FROM public.usuarios u JOIN public.roles r ON r.id_rol = u.id_rol
            WHERE u.id = NEW.operador_id AND u.estado = 'ACTIVO' AND r.nombre_rol = 'OPERADOR';
        IF NOT FOUND THEN
            RAISE EXCEPTION 'El operador debe ser una cuenta activa con rol OPERADOR' USING ERRCODE = '23514';
        END IF;
        SELECT estado INTO estado_unidad FROM public.unidades WHERE id = NEW.unidad_id FOR UPDATE;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'La unidad no existe' USING ERRCODE = '23503';
        END IF;
        IF estado_unidad <> 'OPERATIVA' THEN
            RAISE EXCEPTION 'La unidad está fuera de servicio' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_asignacion BEFORE INSERT OR UPDATE ON public.asignaciones
    FOR EACH ROW EXECUTE FUNCTION public.validar_asignacion();

CREATE FUNCTION public.iniciar_atencion_incidente() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    UPDATE public.incidentes SET estado = 'EN_ATENCION'
        WHERE id = NEW.incidente_id AND estado = 'PENDIENTE';
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_iniciar_atencion AFTER INSERT ON public.asignaciones
    FOR EACH ROW EXECUTE FUNCTION public.iniciar_atencion_incidente();

CREATE FUNCTION public.validar_incidente() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'PENDIENTE' OR NEW.prioridad IS NOT NULL THEN
            RAISE EXCEPTION 'El reporte comienza PENDIENTE y sin prioridad' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    IF OLD.estado IN ('FINALIZADO', 'CANCELADO') THEN
        RAISE EXCEPTION 'Un incidente cerrado conserva su historial' USING ERRCODE = '23514';
    END IF;
    IF NEW.estado IS DISTINCT FROM OLD.estado THEN
        IF NEW.estado = 'PENDIENTE' THEN
            RAISE EXCEPTION 'No se permite regresar un incidente a PENDIENTE' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado = 'EN_ATENCION' AND NOT EXISTS (
            SELECT 1 FROM public.asignaciones WHERE incidente_id = NEW.id
                AND estado IN ('ASIGNADA', 'EN_ATENCION')
        ) THEN
            RAISE EXCEPTION 'La atención requiere una asignación activa' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado IN ('FINALIZADO', 'CANCELADO') AND EXISTS (
            SELECT 1 FROM public.asignaciones WHERE incidente_id = NEW.id
                AND estado IN ('ASIGNADA', 'EN_ATENCION')
        ) THEN
            RAISE EXCEPTION 'Hay asignaciones activas; no se puede cerrar el incidente' USING ERRCODE = '23514';
        END IF;
        IF NEW.estado = 'FINALIZADO' AND NOT EXISTS (
            SELECT 1 FROM public.asignaciones WHERE incidente_id = NEW.id AND estado = 'FINALIZADA'
        ) THEN
            RAISE EXCEPTION 'Debe existir al menos una atención finalizada' USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_incidente BEFORE INSERT OR UPDATE ON public.incidentes
    FOR EACH ROW EXECUTE FUNCTION public.validar_incidente();

CREATE VIEW public.unidades_disponibles AS
SELECT u.* FROM public.unidades u
WHERE u.estado = 'OPERATIVA' AND NOT EXISTS (
    SELECT 1 FROM public.asignaciones a
    WHERE a.unidad_id = u.id AND a.estado IN ('ASIGNADA', 'EN_ATENCION')
);

-- El historial se conserva; el flujo utiliza cancelación, no borrado de reportes.
CREATE FUNCTION public.impedir_borrado_historial() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'No se permite borrar incidentes o asignaciones; utilice el flujo de cancelación'
        USING ERRCODE = '23514';
END;
$$;
CREATE TRIGGER trg_conservar_incidente BEFORE DELETE ON public.incidentes
    FOR EACH ROW EXECUTE FUNCTION public.impedir_borrado_historial();
CREATE TRIGGER trg_conservar_asignacion BEFORE DELETE ON public.asignaciones
    FOR EACH ROW EXECUTE FUNCTION public.impedir_borrado_historial();

-- La autorización de quién puede consultar/cambiar prioridad o cerrar un incidente
-- corresponde a la API. Estos triggers no sustituyen la validación del JWT.
COMMIT;
