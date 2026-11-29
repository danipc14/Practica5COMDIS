-- esquema de la base de datos del chat (sqlite)
-- se ejecuta cada vez que arranca el servidor, por eso todo lleva if not exists

-- usuarios registrados, la clave nunca se guarda en claro, solo el hash pbkdf2 y su sal
CREATE TABLE IF NOT EXISTS usuarios (
    nombre TEXT PRIMARY KEY,
    hash   TEXT NOT NULL,
    sal    TEXT NOT NULL
);

-- amistades confirmadas, como es biyectiva guardamos cada pareja una sola vez
-- con usuario1 < usuario2 para que no pueda haber (ana, luis) y (luis, ana) a la vez
CREATE TABLE IF NOT EXISTS amistades (
    usuario1 TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    usuario2 TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    PRIMARY KEY (usuario1, usuario2),
    CHECK (usuario1 < usuario2)
);

-- solicitudes pendientes de aceptar, se guardan aunque el destino no este conectado
CREATE TABLE IF NOT EXISTS solicitudes (
    origen  TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    destino TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    fecha   INTEGER NOT NULL,
    PRIMARY KEY (origen, destino),
    CHECK (origen <> destino)
);

-- grupos de amistad con nombre, PRIVADOS de cada usuario (no compartidos)
CREATE TABLE IF NOT EXISTS grupos (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    propietario TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    nombre     TEXT NOT NULL,
    creado     INTEGER NOT NULL,
    UNIQUE (propietario, nombre)
);

-- miembros de un grupo. NO crea amistad (amistades es aparte); miembro = usuario registrado
CREATE TABLE IF NOT EXISTS miembros_grupo (
    grupo   INTEGER NOT NULL REFERENCES grupos(id) ON DELETE CASCADE,
    usuario TEXT NOT NULL REFERENCES usuarios(nombre) ON DELETE CASCADE,
    PRIMARY KEY (grupo, usuario)
);
