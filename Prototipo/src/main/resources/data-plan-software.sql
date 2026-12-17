-- Plan de estudios de Ingeniería de Software (UNI, plan 2021) y oferta del período 2027-I para alumnos de 8.º ciclo.
-- Se carga solo en el perfil prod. Generado a partir de docs/PLAN_ESTUDIOS-_INGENIERIA-SOFTWARE_11-07-2021-CF-V1.pdf.
-- Cada INSERT es idempotente (por id): no repone cupos consumidos ni pisa cambios hechos desde el panel.
--
-- Notas sobre el plan:
-- * El sistema admite un prerrequisito por curso. Si el plan pide dos, se usa el del ciclo más avanzado.
-- * El código SI605 está repetido en el plan (Investigación de Operaciones y el electivo Arquitectura Empresarial);
--   el electivo se registra como SI605E.
-- * SW111 Transformación Digital pide SW-118, que no existe en el plan: queda sin prerrequisito y sin sección.
-- * Los horarios no están en el plan: son una propuesta editable desde el panel (Cursos y secciones).

-- Si la base ya tenía el catálogo de demostración, se retira de la oferta (sin borrar su historial).
UPDATE seccion SET activo = FALSE WHERE curso_id IN (SELECT id FROM curso WHERE codigo IN ('CC101', 'CC201', 'MA201', 'CC301') OR (codigo = 'SW301' AND nombre = 'Construcción de software'));
UPDATE curso SET activo = FALSE WHERE codigo IN ('CC101', 'CC201', 'MA201', 'CC301');

UPDATE curso SET codigo = 'DEMO-SW301', activo = FALSE WHERE codigo = 'SW301' AND nombre = 'Construcción de software';


-- Ciclo 1
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 101, 'FB101', 'Geometría Analítica', 3, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 101);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 102, 'BMA01', 'Cálculo Diferencial', 5, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 102);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 103, 'BQU01', 'Química I', 5, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 103);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 104, 'BRC01', 'Redacción y Comunicación', 2, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 104);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 105, 'SW101', 'Introducción a la Ingeniería de Software', 3, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 105);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 106, 'BIC01', 'Introducción a la Computación', 2, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 106);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 107, 'HU102', 'Desarrollo Personal', 2, CAST(NULL AS BIGINT), 1, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 107);

-- Ciclo 2
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 108, 'BMA03', 'Álgebra Lineal', 4, 101, 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 108);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 109, 'BMA02', 'Cálculo Integral', 5, 102, 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 109);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 110, 'FB301', 'Matemática Discreta', 3, 108, 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 110);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 111, 'BFI01', 'Física I', 5, CAST(NULL AS BIGINT), 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 111);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 112, 'TE205', 'Dibujo y Geometría Descriptiva', 2, 101, 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 112);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 113, 'SI205', 'Algoritmia y Estructura de Datos', 3, 105, 2, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 113);

-- Ciclo 3
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 114, 'FB303', 'Cálculo Multivariable', 5, 109, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 114);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 115, 'FB305', 'Estadística y Probabilidades', 3, 109, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 115);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 116, 'FB401', 'Física II', 5, 111, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 116);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 117, 'SW305', 'Algoritmia y Estructura de Datos Avanzada', 3, 113, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 117);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 118, 'SW301', 'Arquitectura de Computadoras I', 2, 110, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 118);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 119, 'SW303', 'Lenguajes de Programación I (Imperativo)', 4, 113, 3, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 119);

-- Ciclo 4
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 120, 'FB403', 'Ecuaciones Diferenciales', 5, 114, 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 120);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 121, 'BEF01', 'Ética y Filosofía Política', 2, CAST(NULL AS BIGINT), 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 121);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 122, 'SW401', 'Análisis y Modelamiento de Datos', 4, 117, 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 122);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 123, 'SW405', 'Ingeniería de Requerimientos I', 3, 119, 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 123);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 124, 'SW407', 'Sistemas Operativos', 3, 118, 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 124);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 125, 'SW403', 'Lenguaje de Programación II (Orientado a Objetos)', 4, 119, 4, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 125);

-- Ciclo 5
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 126, 'BEG01', 'Economía General', 3, CAST(NULL AS BIGINT), 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 126);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 127, 'BRN01', 'Realidad Nacional, Constitución y Derechos Humanos', 3, CAST(NULL AS BIGINT), 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 127);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 128, 'SW501', 'Arquitectura de Computadoras II', 3, 118, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 128);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 129, 'SW503', 'Análisis y Modelamiento de Comportamiento', 4, 125, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 129);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 130, 'SW505', 'Construcción de Software I', 4, 123, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 130);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 131, 'SW507', 'Redes y Comunicaciones', 3, 124, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 131);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 132, 'HU501', 'Taller de Efectividad Personal', 2, 107, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 132);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 133, 'SI505', 'Diseño de Base de Datos', 3, 122, 5, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 133);

-- Ciclo 6
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 134, 'SW608', 'Lenguajes de Dominio Específico', 4, 129, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 134);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 135, 'SW609', 'Sistemas de Gestión de Base de Datos', 4, 133, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 135);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 136, 'SW601', 'Ética en la Ingeniería de Software', 2, 121, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 136);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 137, 'FB405', 'Estadística Aplicada', 3, 115, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 137);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 138, 'SI605', 'Investigación de Operaciones', 3, 115, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 138);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 139, 'SW603', 'Diseño de Software', 3, 129, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 139);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 140, 'SW605', 'Ingeniería de Requerimientos II', 3, 123, 6, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 140);

-- Ciclo 7
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 141, 'SW701', 'Gestión del Mantenimiento, Configuración y Cambios del Software', 3, 135, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 141);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 142, 'SW705', 'Taller de Ingeniería de Software I', 2, 140, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 142);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 143, 'SW707', 'Construcción de Software II', 3, 130, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 143);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 144, 'SW708', 'Arquitectura de Soluciones de Software', 3, 130, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 144);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 145, 'SW709', 'Verificación y Validación del Software', 3, 139, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 145);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 146, 'SW703', 'Sistemas Embebidos y en Tiempo Real', 3, 131, 7, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 146);

-- Ciclo 8
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 147, 'SW803', 'Aprendizaje Automático I', 4, 137, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 147);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 148, 'SW805', 'Ingeniería Económica para Software', 3, 126, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 148);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 149, 'SW809', 'Aseguramiento de Calidad del Software', 3, 145, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 149);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 150, 'SW807', 'Procesos de Ingeniería de Software', 3, 143, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 150);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 151, 'GS804', 'Administración de Empresas de Software', 3, 126, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 151);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 152, 'HU801', 'Taller de Efectividad Profesional', 2, 132, 8, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 152);

-- Ciclo 9
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 153, 'SW901', 'Aprendizaje Automático II', 4, 147, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 153);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 154, 'SW902', 'Proyecto de Tesis en Ingeniería de Software I', 2, 150, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 154);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 155, 'SW903', 'Taller de Innovación y Tecnologías Emergentes', 3, 147, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 155);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 156, 'SW904', 'Seguridad en Redes y Desarrollo de Software Seguro', 3, 150, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 156);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 157, 'SW907', 'Metodologías Ágiles para Proyectos de Software', 2, 149, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 157);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 158, 'SW905', 'Taller de Ingeniería de Software II', 2, 142, 9, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 158);

-- Ciclo 10
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 159, 'SW001', 'Proyecto de Tesis en Ingeniería de Software II', 2, 154, 10, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 159);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 160, 'SW002', 'Tópicos Especiales en Ingeniería de Software', 3, 149, 10, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 160);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 161, 'SW003', 'Gestión de Servicios del Software', 3, 157, 10, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 161);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 162, 'SW004', 'Gestión de Proyectos de Software', 3, 158, 10, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 162);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 163, 'SW005', 'Taller de Emprendimiento en Base a Soluciones de Software', 2, 155, 10, FALSE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 163);

-- Electivos
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 164, 'SI807', 'Sistemas de Inteligencia de Negocios', 3, 135, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 164);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 165, 'SI902', 'Ingeniería de Sistemas de Servicios', 3, 144, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 165);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 166, 'FB402', 'Cálculo Numérico', 3, 110, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 166);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 167, 'SW111', 'Transformación Digital', 3, CAST(NULL AS BIGINT), CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 167);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 168, 'SW112', 'Computación Gráfica', 3, 117, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 168);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 169, 'SW113', 'Cloud Computing', 3, 144, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 169);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 170, 'SW114', 'Big Data / Data Science', 3, 147, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 170);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 171, 'SW115', 'Computación Paralela', 3, 144, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 171);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 172, 'SW116', 'Taller de Design Thinking', 2, 155, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 172);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 173, 'SW110', 'Seguridad de la Información', 3, 156, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 173);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 174, 'SW117', 'Marketing Digital', 3, 155, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 174);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 175, 'SI605E', 'Arquitectura Empresarial', 3, 150, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 175);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 176, 'SW119', 'Principios de UX/UI', 3, 123, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 176);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 177, 'SW120', 'Desarrollo de Aplicaciones Móviles', 3, 142, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 177);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 178, 'SW121', 'Desarrollo de Aplicaciones Web', 3, 142, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 178);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 179, 'SW122', 'Internet de las Cosas y Nanocosas', 3, 146, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 179);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 180, 'SW123', 'Desarrollo de Videojuegos', 3, 168, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 180);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 181, 'SW124', 'Industria 4.0', 3, 150, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 181);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 182, 'SW125', 'Ciberseguridad y Hackeo Ético', 3, 149, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 182);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 183, 'SW126', 'Gestión de Servicios TI', 2, 141, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 183);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 184, 'SW127', 'Modelo del Proceso de Desarrollo de Software', 3, 149, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 184);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 185, 'SW128', 'Desarrollo de Aplicaciones Biométricas', 3, 147, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 185);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 186, 'SW129', 'Sistemas Georreferenciales', 2, 134, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 186);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 187, 'SW130', 'Taller de Desarrollo y Operaciones Continuas', 2, 141, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 187);
INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito, ciclo, electivo) SELECT 188, 'SW132', 'Taller de Desarrollo Seguro', 2, 156, CAST(NULL AS INT), TRUE WHERE NOT EXISTS (SELECT 1 FROM curso WHERE id = 188);

-- Oferta 2027-I: los 6 cursos del 8.º ciclo (secciones A mañana y B tarde) y los electivos que ya puede
-- llevar quien aprobó hasta el 7.º ciclo. Sesiones: ids 501 en adelante.
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 101, 147, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 101);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 501, 101, 'TEORIA', 1, 480, 660 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 501);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 502, 101, 'PRACTICA', 3, 480, 600 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 502);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 102, 147, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 102);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 503, 102, 'TEORIA', 1, 840, 1020 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 503);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 504, 102, 'PRACTICA', 3, 840, 960 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 504);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 103, 148, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 103);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 505, 103, 'TEORIA', 2, 480, 600 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 505);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 506, 103, 'PRACTICA', 4, 480, 600 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 506);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 104, 148, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 104);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 507, 104, 'TEORIA', 2, 840, 960 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 507);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 508, 104, 'PRACTICA', 4, 840, 960 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 508);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 105, 149, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 105);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 509, 105, 'TEORIA', 1, 660, 780 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 509);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 510, 105, 'PRACTICA', 5, 480, 600 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 510);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 106, 149, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 106);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 511, 106, 'TEORIA', 1, 1020, 1140 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 511);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 512, 106, 'PRACTICA', 5, 840, 960 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 512);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 107, 150, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 107);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 513, 107, 'TEORIA', 2, 600, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 513);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 514, 107, 'PRACTICA', 3, 600, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 514);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 108, 150, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 108);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 515, 108, 'TEORIA', 2, 960, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 515);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 516, 108, 'PRACTICA', 3, 960, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 516);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 109, 151, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 109);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 517, 109, 'TEORIA', 4, 600, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 517);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 518, 109, 'PRACTICA', 5, 600, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 518);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 110, 151, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 110);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 519, 110, 'TEORIA', 4, 960, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 519);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 520, 110, 'PRACTICA', 5, 960, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 520);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 111, 152, 'A', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 111);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 521, 111, 'PRACTICA', 6, 480, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 521);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 112, 152, 'B', 8, 8 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 112);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 522, 112, 'PRACTICA', 6, 840, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 522);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 113, 164, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 113);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 523, 113, 'TEORIA', 1, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 523);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 524, 113, 'PRACTICA', 3, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 524);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 114, 165, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 114);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 525, 114, 'TEORIA', 2, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 525);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 526, 114, 'PRACTICA', 4, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 526);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 115, 166, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 115);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 527, 115, 'TEORIA', 4, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 527);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 528, 115, 'PRACTICA', 5, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 528);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 116, 168, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 116);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 529, 116, 'TEORIA', 5, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 529);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 530, 116, 'PRACTICA', 3, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 530);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 117, 169, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 117);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 531, 117, 'TEORIA', 2, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 531);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 532, 117, 'PRACTICA', 4, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 532);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 118, 171, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 118);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 533, 118, 'TEORIA', 1, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 533);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 534, 118, 'PRACTICA', 6, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 534);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 119, 176, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 119);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 535, 119, 'TEORIA', 3, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 535);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 536, 119, 'PRACTICA', 5, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 536);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 120, 177, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 120);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 537, 120, 'TEORIA', 2, 1140, 1260 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 537);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 538, 120, 'PRACTICA', 6, 840, 960 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 538);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 121, 178, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 121);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 539, 121, 'TEORIA', 4, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 539);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 540, 121, 'PRACTICA', 6, 960, 1080 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 540);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 122, 179, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 122);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 541, 122, 'TEORIA', 6, 600, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 541);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 542, 122, 'PRACTICA', 2, 1200, 1320 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 542);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 123, 183, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 123);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 543, 123, 'TEORIA', 3, 720, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 543);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 124, 186, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 124);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 544, 124, 'TEORIA', 4, 780, 840 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 544);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 545, 124, 'PRACTICA', 6, 1080, 1200 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 545);
INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) SELECT 125, 187, 'A', 5, 5 WHERE NOT EXISTS (SELECT 1 FROM seccion WHERE id = 125);
INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) SELECT 546, 125, 'PRACTICA', 6, 480, 720 WHERE NOT EXISTS (SELECT 1 FROM sesion WHERE id = 546);
