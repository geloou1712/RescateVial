-- Catálogo inicial de unidades. Seguro para volver a ejecutar.
INSERT INTO public.tipos_unidad (nombre, descripcion)
VALUES
    ('Ambulancia', 'Atención médica prehospitalaria'),
    ('Grúa', 'Auxilio mecánico y remolque'),
    ('Protección Civil', 'Atención y prevención de riesgos'),
    ('Rescate', 'Atención de rescate y emergencias')
ON CONFLICT (nombre) DO NOTHING;
