# Chat P2P con Java RMI

Práctica 5 de Computación Distribuida: mensajería instantánea con Java RMI.
Java 21, Maven, Swing y SQLite.

El servidor gestiona las cuentas, las sesiones y las amistades, y avisa a cada cliente de qué amigos se conectan o se desconectan. **Los mensajes de chat nunca pasan por el servidor**: van directamente de un cliente a otro.

Implementa el apartado (c) (amistades dinámicas con base de datos, registro y solicitudes de amistad), que incluye el (b) (amistades iniciales en la base de datos y cambio de clave) y el (a) (varios clientes, avisos de conexión y desconexión y chat entre clientes).

## Estructura

```
src/main/java/com/daniel/
├── compartido/   IServidor, ICliente, IPeer, Mensaje, ExcepcionChat
├── servidor/     Servidor, ServidorImpl, GestorSesiones, BaseDatos, Seguridad
└── cliente/      Cliente, ClienteImpl, PeerImpl, Conversacion, GestorConversacion
    └── gui/      VentanaLogin, VentanaRegistro, DialogoCambiarClave, PanelSolicitudes,
                  VentanaPrincipal, PanelChat
src/main/resources/bd/   esquema.sql, datos_iniciales.sql
servidor.policy, cliente.policy
```

## Ejecutar

Solo hace falta Java 21: el proyecto incluye el Maven Wrapper (`mvnw`), que descarga Maven la primera vez. Los comandos se lanzan desde la carpeta del proyecto.

```bash
# servidor: pregunta la IP de esta máquina (muestra las disponibles; Enter = localhost)
./runServer.sh

# cliente: uno por terminal; pregunta la IP del servidor (Enter = localhost) y detecta la suya
./runClient.sh
```

En Windows se usan `runServer.bat` y `runClient.bat`. Los scripts ejecutan `./mvnw -q compile exec:exec@servidor` y `./mvnw -q compile exec:exec@cliente`.

También se pueden pasar los datos como argumentos (en IntelliJ, en *Program arguments*):
- Servidor: `[ipDeEstaMaquina]`
- Cliente: `[ipServidor] [puertoRegistro] [miIp] [puertoCliente] [usuario] [clave]` (con usuario y clave entra directamente, sin la ventana de login)

La base de datos `chat.db` se crea sola la primera vez, con los usuarios de prueba `ana`, `luis`, `marta` y `pedro` (clave `123456`).

Para usarlo en varias máquinas, en el servidor hay que escribir su IP de red (no `localhost`) y en cada cliente la IP del servidor. El firewall tiene que dejar pasar las conexiones, porque el servidor llama a los clientes y los clientes se llaman entre sí en puertos aleatorios.

## Funcionamiento

1. **Registro y login.** El cliente obtiene el stub del servidor con `Naming.lookup`. En el login le pasa los stubs de sus dos objetos remotos (`ICliente` e `IPeer`) y recibe un token de sesión, que se usa en el resto de operaciones.
2. **Conexión.** Cuando un usuario entra, el servidor avisa a sus amigos conectados con `amigoConectado` y a él le avisa de los amigos que ya estaban en línea. Cada aviso lleva el stub `IPeer` del otro y una clave de canal aleatoria para esa pareja. Al salir (o si el cliente se cae y falla el ping), se avisa con `amigoDesconectado`.
3. **Mensajes.** El cliente llama a `recibirMensaje` sobre el stub `IPeer` del amigo, así que el mensaje va directo a su máquina. El receptor comprueba que el remitente es un amigo conectado y que la clave de canal coincide.
4. **Amistades.** Las solicitudes se guardan en la base de datos aunque el destinatario no esté conectado. La amistad se crea cuando el otro la acepta y es siempre en los dos sentidos. También se puede eliminar.

## Seguridad

- Token de sesión aleatorio en todas las operaciones: el servidor saca el usuario del token, así que nadie puede actuar en nombre de otro.
- Clave de canal por pareja de amigos para que nadie pueda hacerse pasar por otro en los mensajes.
- Bloqueo de 30 s tras 5 intentos de login fallidos.
- Validación de nombres, claves y mensajes, y `PreparedStatement` en todas las consultas.
- Timeout en las llamadas RMI, filtro de deserialización, un hilo de avisos por cliente y ping para detectar clientes caídos.

Limitaciones: las contraseñas se guardan en claro en la base de datos y la comunicación RMI no va cifrada. Se resolvería guardando un hash con sal y usando RMI sobre TLS. El `SecurityManager` está obsoleto en Java 21 y no se activa; los ficheros `.policy` se incluyen solo como referencia.
