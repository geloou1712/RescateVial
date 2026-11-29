-- Carga inicial incremental; requiere la tabla tipos_incidente ya existente.
-- No recrea tablas, no fija IDs y no modifica ni reactiva filas existentes.
BEGIN;
INSERT INTO public.tipos_incidente (nombre, descripcion) VALUES
    ('Choque', 'Colisión entre vehículos'),
    ('Avería', 'Falla mecánica de un vehículo'),
    ('Obstáculo', 'Objeto que bloquea la vía')
ON CONFLICT (nombre) DO NOTHING;
COMMIT;
