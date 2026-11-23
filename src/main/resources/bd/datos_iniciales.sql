-- datos de prueba, solo se cargan la primera vez (cuando la tabla usuarios esta vacia)
-- los usuarios (ana, luis, marta, pedro) los crea BaseDatos desde java para guardar
-- la clave con hash y sal, aqui no puede ir ninguna clave en claro

-- grupos de amigos estaticos (apartado b), siempre con usuario1 < usuario2
INSERT INTO amistades (usuario1, usuario2) VALUES ('ana', 'luis');
INSERT INTO amistades (usuario1, usuario2) VALUES ('ana', 'marta');
INSERT INTO amistades (usuario1, usuario2) VALUES ('luis', 'pedro');

-- una solicitud pendiente para probar que se entrega al conectarse
INSERT INTO solicitudes (origen, destino, fecha) VALUES ('pedro', 'ana', 0);
