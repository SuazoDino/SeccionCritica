-- Alumnos de prueba (Ana, Luis, María y Carla). No se cargan en el perfil prod: allí los registra la coordinación.
-- Va después de data-catalogo-demo.sql porque los aprobados apuntan a cursos.

INSERT INTO estudiante (id, nombre, codigo, max_creditos) SELECT 1, 'Ana Torres', '20230001A', 12 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 1);
INSERT INTO estudiante (id, nombre, codigo, max_creditos) SELECT 2, 'Luis Ramos', '20230002B', 8 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 2);
INSERT INTO estudiante (id, nombre, codigo, max_creditos) SELECT 3, 'María Flores', '20230003C', 20 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 3);

-- Carrera y ciclo de los estudiantes de demostración (solo si aún tienen los valores por omisión).
UPDATE estudiante SET carrera = 'Ingeniería de Software', ciclo = 5 WHERE id = 1 AND ciclo = 1;
UPDATE estudiante SET carrera = 'Ingeniería de Sistemas', ciclo = 3 WHERE id = 2 AND ciclo = 1;
UPDATE estudiante SET carrera = 'Ciencia de la Computación', ciclo = 7 WHERE id = 3 AND ciclo = 1;

-- Cuentas pendientes de activación: cada estudiante crea su contraseña con el enlace enviado a su correo.
-- En el perfil demo, data-demo.sql les asigna la contraseña de demostración.
INSERT INTO cuenta (estudiante_id, correo) SELECT 1, 'ana.torres@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 1);
INSERT INTO cuenta (estudiante_id, correo) SELECT 2, 'luis.ramos@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 2);
INSERT INTO cuenta (estudiante_id, correo) SELECT 3, 'maria.flores@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 3);
INSERT INTO estudiante (id, nombre, codigo, max_creditos) SELECT 6, 'Carla Ríos', '20230006F', 12 WHERE NOT EXISTS (SELECT 1 FROM estudiante WHERE id = 6);
INSERT INTO cuenta (estudiante_id, correo) SELECT 6, 'carla.rios@uni.pe' WHERE NOT EXISTS (SELECT 1 FROM cuenta WHERE estudiante_id = 6);
UPDATE estudiante SET carrera = 'Ingeniería de Software', ciclo = 2 WHERE id = 6 AND ciclo = 1;

INSERT INTO aprobado (estudiante_id, curso_id) SELECT 1, 1 WHERE NOT EXISTS (SELECT 1 FROM aprobado WHERE estudiante_id = 1 AND curso_id = 1);
INSERT INTO aprobado (estudiante_id, curso_id) SELECT 3, 1 WHERE NOT EXISTS (SELECT 1 FROM aprobado WHERE estudiante_id = 3 AND curso_id = 1);
