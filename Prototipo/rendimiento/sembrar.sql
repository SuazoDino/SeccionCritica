-- Alumnos de carga para la medición de rendimiento (NO usar en producción).
-- 200 alumnos de 8.º ciclo (códigos 2099xxxxP) con la contraseña de prueba Matricula2026 y los
-- obligatorios de los ciclos 1 a 7 aprobados, igual que un alumno registrado desde el panel.
-- Uso: docker exec -i <contenedor-db> psql -U seccion -d seccioncritica < rendimiento/sembrar.sql
INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo)
SELECT 9000 + n, 'Alumno Carga ' || n, '2099' || lpad(n::text, 4, '0') || 'P', 24, 'Ingeniería de Software', 8
FROM generate_series(1, 200) n
WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 9000 + n);

INSERT INTO cuenta (estudiante_id, correo, clave_hash)
SELECT 9000 + n, 'carga' || n || '@uni.pe', '$2a$10$14j6fa5SqAJ0aXOGDQDKzO.Q/w7Wd7xHgiSMvudW3QKyLQggKh5Hy'
FROM generate_series(1, 200) n
WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 9000 + n);

INSERT INTO aprobado (estudiante_id, curso_id)
SELECT e.id, c.id FROM estudiante e CROSS JOIN curso c
WHERE e.id BETWEEN 9001 AND 9200 AND c.activo AND NOT c.electivo AND c.ciclo IS NOT NULL AND c.ciclo < 8
  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = e.id AND a.curso_id = c.id);
