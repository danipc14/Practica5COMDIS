# Chat — mensajería instantánea distribuida con Java RMI

Aplicación distribuida (**Practica5**, paquete `com.daniel`, **JDK 21**, **Maven**, **Swing**, **SQLite**).

**Servidor** = registro RMI + presencia + cuentas + amistades. **Clientes** = objetos RMI remotos
que además se sirven entre sí. **Los mensajes de chat NUNCA pasan por el servidor: son P2P
cliente→cliente.** Escenario principal **(c)** (amistad dinámica + BD + registro + cambio de clave);
cubre **(b)** (seeds estáticos + `cambiarClave`) y por tanto **(a)** (conexión de varios clientes, avisos de conexión/desconexión y chat P2P).

## Estructura

```
src/main/java/com/daniel/
├── compartido/   IServidor, ICliente, IPeer, Mensaje, ExcepcionChat   (contrato RMI, JUNTOS)
├── servidor/     Servidor, ServidorImpl, GestorSesiones, BaseDatos, Seguridad   [A]
└── cliente/      Cliente, ClienteImpl, PeerImpl, Conversacion, GestorConversacion [B]
                  gui/ VentanaLogin, VentanaRegistro, DialogoCambiarClave, PanelSolicitudes [A]
                       VentanaPrincipal, PanelChat [B]
src/main/resources/bd/   esquema.sql, datos_iniciales.sql
servidor.policy  cliente.policy
src/test/java/   JUnit 5
```

## Compilar y probar

```bash
mvn clean verify        # compila + tests (JUnit 5)
```

## Ejecutar

```bash
CP="target/classes:$(mvn -q dependency:build-classpath -Dmdep.outputFile=/dev/stdout)"

# 1) SERVIDOR (puerto registro 1099; BD chat.db; seeds si vacia)
java -Djava.rmi.server.hostname=localhost -cp "$CP" com.daniel.servidor.Servidor localhost

# 2) CLIENTE(S)  (en otra terminal/máquina)
java -Djava.rmi.server.hostname=localhost -cp "$CP" com.daniel.cliente.Cliente localhost 1099 localhost 0
#   args: [hostServidor] [puertoRegistro] [miHostname] [puertoCliente] [usuario] [clave]
#   login directo sin GUI de login:
java -Djava.rmi.server.hostname=localhost -cp "$CP" com.daniel.cliente.Cliente localhost 1099 localhost 0 ana 123456
```

Usuarios seed `ana/luis/marta/pedro`, clave `123456`. `chat.db` se crea sola.

**Red real (varias máquinas):** poner `-Djava.rmi.server.hostname=<IP-alcanzable>` en servidor y cliente;
el cliente debe ser **alcanzable** (puerto propio + firewall) porque el servidor hace callbacks y los
peers llaman P2P. `Servidor` acepta `args[0]` como hostname.

## Flujo

1. **Registro** `registrar(usuario, clave)`. **Login** `login(usuario, clave, ICliente, IPeer)`→token.
2. **Conectar**: notificar `amigoConectado` a amigos online + `amigoConectado` al recién llegado por
   cada amigo; `claveCanal` por pareja; `getAmigos`; `getSolicitudesPendientes`. **Desconectar**
   (`logout`/caída/`ping`): `amigoDesconectado` a amigos. *(Solo a amigos.)*
3. **P2P**: `IPeer.recibirMensaje(Mensaje, claveCanal)` directo; receptor valida `esValido`,
   amigo conectado, `claveCanal`, remitente≠yo. **Nada de chat por `IServidor`.**
4. **Amistad**: `solicitarAmistad` → pendiente persistente → `nuevaSolicitud` → `responderSolicitud`
   (confirmar) → `nuevoAmigo` a ambos; **biyectiva**; `eliminarAmigo`; pendientes si offline.
   `cambiarClave(token, actual, nueva)`. (c) = tablas `usuarios/amistades/solicitudes`.

## Seguridad

PBKDF2-HmacSHA256 100k + sal; `MessageDigest.isEqual`; `SecureRandom`; `char[]`+limpieza; token sesión +
`claveCanal`; anti brute-force; `PreparedStatement`; `jdk.serialFilter`; `responseTimeout`;
`ExcepcionChat` sin internos. **JDK 21 no usa `SecurityManager`**; `servidor.policy`/`cliente.policy`
inactivas salvo `-Djava.security.manager=allow -Djava.security.policy=...` (p.ej. JDK 17); no
`AllPermission`. **Sin TLS** (RMI en claro / `claveCanal` best-effort) — ver notas. P2P `claveCanal`
no es autenticación criptográfica; producción → TLS mutuo. **Sin TLS mutuo, no hay garantía de
confidencialidad ni auth P2P fuerte.**

## TR2

Parejas. **A** servidor+BD+`servidor.policy`+`VentanaLogin/Registro/DialogoCambiarClave/PanelSolicitudes`;
**B** cliente RMI+P2P+`VentanaPrincipal/PanelChat`+`cliente.policy`; **`compartido` JUNTOS**.
`git` PR + revisión cruzada; `mvn clean verify`. Memoria + ética.


## Grupos de amistad con nombre 

`crearGrupo(token,nombre)`, `eliminarGrupo`, `getGrupos`, `getMiembrosGrupo`, `anadirMiembroGrupo`, `quitarMiembroGrupo`.
Grupos **privados por usuario**; miembro = **usuario registrado**; **NO crea ni sustituye amistad** (`amistades` sigue separada); **no pasa por `IPeer`**; P2P y notificaciones siguen exigiendo amistad. Tablas `grupos` + `miembros_grupo`. GUI `PanelGrupos`.
