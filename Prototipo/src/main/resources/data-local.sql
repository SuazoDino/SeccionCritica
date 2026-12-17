-- Perfil local: alumnos de prueba de 8.º ciclo sobre el plan real (data-plan-software.sql).
-- Contraseña Matricula2026 para Ana, Luis y María; Carla queda sin activar para probar el primer acceso.
-- Igual que al registrar desde el panel, se les dan por aprobados los obligatorios de los ciclos 1 a 7.
INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo) SELECT 1, 'Ana Torres', '20230001A', 24, 'Ingeniería de Software', 8 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 1);
INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo) SELECT 2, 'Luis Ramos', '20230002B', 24, 'Ingeniería de Software', 8 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 2);
INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo) SELECT 3, 'María Flores', '20230003C', 24, 'Ingeniería de Software', 8 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 3);
INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo) SELECT 6, 'Carla Ríos', '20230006F', 24, 'Ingeniería de Software', 8 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 6);

INSERT INTO cuenta (estudiante_id, correo) SELECT 1, 'ana.torres@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 1);
INSERT INTO cuenta (estudiante_id, correo) SELECT 2, 'luis.ramos@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 2);
INSERT INTO cuenta (estudiante_id, correo) SELECT 3, 'maria.flores@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 3);
INSERT INTO cuenta (estudiante_id, correo) SELECT 6, 'carla.rios@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 6);

INSERT INTO aprobado (estudiante_id, curso_id)
SELECT e.id, c.id FROM estudiante e CROSS JOIN curso c
WHERE e.id IN (1, 2, 3, 6) AND c.activo AND NOT c.electivo AND c.ciclo IS NOT NULL AND c.ciclo < 8
  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = e.id AND a.curso_id = c.id);
