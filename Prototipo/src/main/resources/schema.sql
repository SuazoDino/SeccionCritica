CREATE TABLE IF NOT EXISTS estudiante (
    id           BIGINT PRIMARY KEY,
    nombre       VARCHAR(120) NOT NULL,
    codigo       VARCHAR(20)  NOT NULL UNIQUE,
    max_creditos INT          NOT NULL CHECK (max_creditos > 0)
);

CREATE TABLE IF NOT EXISTS curso (
    id            BIGINT PRIMARY KEY,
    codigo        VARCHAR(20)  NOT NULL UNIQUE,
    nombre        VARCHAR(120) NOT NULL,
    creditos      INT          NOT NULL CHECK (creditos > 0),
    prerrequisito BIGINT REFERENCES curso (id)
);

CREATE TABLE IF NOT EXISTS aprobado (
    estudiante_id BIGINT REFERENCES estudiante (id),
    curso_id      BIGINT REFERENCES curso (id),
    PRIMARY KEY (estudiante_id, curso_id)
);

-- El horario de cada sección vive en la tabla sesion (teoría y práctica).
CREATE TABLE IF NOT EXISTS seccion (
    id              BIGINT PRIMARY KEY,
    curso_id        BIGINT      NOT NULL REFERENCES curso (id),
    nombre          VARCHAR(30) NOT NULL,
    cupo_maximo     INT         NOT NULL CHECK (cupo_maximo > 0),
    cupo_disponible INT         NOT NULL,
    CHECK (cupo_disponible BETWEEN 0 AND cupo_maximo)
);

-- Bases creadas con versiones anteriores guardaban un horario duplicado en seccion.
ALTER TABLE seccion DROP COLUMN IF EXISTS dia;
ALTER TABLE seccion DROP COLUMN IF EXISTS inicio;
ALTER TABLE seccion DROP COLUMN IF EXISTS fin;

CREATE TABLE IF NOT EXISTS matricula (
    estudiante_id BIGINT REFERENCES estudiante (id),
    seccion_id    BIGINT REFERENCES seccion (id),
    PRIMARY KEY (estudiante_id, seccion_id)
);

-- inicio y fin en minutos desde las 00:00; la agenda cubre de 07:00 (420) a 22:00 (1320).
CREATE TABLE IF NOT EXISTS sesion (
    id         BIGINT PRIMARY KEY,
    seccion_id BIGINT      NOT NULL REFERENCES seccion (id),
    tipo       VARCHAR(10) NOT NULL CHECK (tipo IN ('TEORIA', 'PRACTICA')),
    dia        INT         NOT NULL CHECK (dia BETWEEN 1 AND 7),
    inicio     INT         NOT NULL CHECK (inicio >= 420),
    fin        INT         NOT NULL CHECK (fin <= 1320),
    CHECK (fin > inicio)
);

-- Acceso: el estudiante inicia sesión con su código; la contraseña se guarda solo como hash BCrypt.
-- clave_hash NULL = cuenta pendiente de activación: el estudiante crea su contraseña con un enlace a su correo.
CREATE TABLE IF NOT EXISTS cuenta (
    estudiante_id     BIGINT PRIMARY KEY REFERENCES estudiante (id),
    correo            VARCHAR(120) NOT NULL UNIQUE,
    clave_hash        VARCHAR(100),
    intentos_fallidos INT          NOT NULL DEFAULT 0,
    bloqueada_hasta   TIMESTAMP WITH TIME ZONE
);

-- Bases creadas con versiones anteriores: contraseña obligatoria y sin control de intentos.
ALTER TABLE cuenta ALTER COLUMN clave_hash DROP NOT NULL;
ALTER TABLE cuenta ADD COLUMN IF NOT EXISTS intentos_fallidos INT NOT NULL DEFAULT 0;
ALTER TABLE cuenta ADD COLUMN IF NOT EXISTS bloqueada_hasta TIMESTAMP WITH TIME ZONE;

-- Enlaces de recuperación de contraseña: se guarda el SHA-256 del token, nunca el token.
CREATE TABLE IF NOT EXISTS recuperacion (
    token_hash    CHAR(64)                 PRIMARY KEY,
    estudiante_id BIGINT                   NOT NULL REFERENCES estudiante (id),
    expira        TIMESTAMP WITH TIME ZONE NOT NULL,
    usado         BOOLEAN                  NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_recuperacion_estudiante ON recuperacion (estudiante_id);
CREATE INDEX IF NOT EXISTS idx_seccion_curso ON seccion (curso_id);
CREATE INDEX IF NOT EXISTS idx_sesion_seccion ON sesion (seccion_id);
CREATE INDEX IF NOT EXISTS idx_matricula_seccion ON matricula (seccion_id);
