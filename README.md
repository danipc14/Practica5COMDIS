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

## Ejecutar

Solo hace falta Java 21: el proyecto incluye el Maven Wrapper (`mvnw`), que descarga Maven la primera vez.
En Windows, usar `mvnw.cmd` en lugar de `./mvnw`. Todo desde la carpeta del proyecto.

```bash
# 1) SERVIDOR: pregunta su IP por terminal (muestra las IPs de la máquina; Enter = localhost)
./runServer.sh

# 2) CLIENTE(S): una terminal por cliente; pregunta la IP del servidor (Enter = localhost),
#    su propia IP se detecta sola
./runClient.sh
```

En Windows: `runServer.bat` y `runClient.bat`. Los scripts solo llaman a
`./mvnw -q compile exec:exec@servidor` y `./mvnw -q compile exec:exec@cliente`.

También se pueden pasar por argumentos (desde IntelliJ: *Program arguments*):
- Servidor: `[ipDeEstaMaquina]`
- Cliente: `[ipServidor] [puertoRegistro] [miIp] [puertoCliente] [usuario] [clave]`
  (con usuario y clave entra directamente sin la ventana de login)

Usuarios seed `ana/luis/marta/pedro`, clave `123456`. `chat.db` se crea sola.

**Red real (varias máquinas):** en el servidor escribir su IP de red (no `localhost`); en cada cliente,
la IP del servidor. El cliente debe ser **alcanzable** (firewall) porque el servidor hace callbacks y
los peers llaman P2P; RMI usa puertos aleatorios, así que el firewall tiene que dejarlos pasar.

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

Claves guardadas en claro en la BD (decisión del grupo); comparación con `MessageDigest.isEqual`; `SecureRandom`; `char[]`+limpieza; token sesión +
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
