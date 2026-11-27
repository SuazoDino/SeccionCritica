-- Solo perfil demo: contraseña Matricula2026 para Ana, Luis y María si aún no tienen una.
-- Carla (20230006F) queda sin activar para mostrar el primer acceso.
UPDATE cuenta SET clave_hash = '$2a$10$14j6fa5SqAJ0aXOGDQDKzO.Q/w7Wd7xHgiSMvudW3QKyLQggKh5Hy'
WHERE estudiante_id IN (1, 2, 3) AND clave_hash IS NULL;

-- Administrador de demostración: usuario admin, contraseña Matricula2026.
INSERT INTO administrador (usuario, nombre, clave_hash)
SELECT 'admin', 'Coordinación académica', '$2a$10$14j6fa5SqAJ0aXOGDQDKzO.Q/w7Wd7xHgiSMvudW3QKyLQggKh5Hy'
WHERE NOT EXISTS (SELECT 1 FROM administrador WHERE usuario = 'admin');
