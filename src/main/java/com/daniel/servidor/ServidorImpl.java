package com.daniel.servidor;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.ICliente;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.IServidor;
import com.daniel.servidor.GestorSesiones.Sesion;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// implementacion del servidor, hereda de unicastremoteobject e implementa la interfaz remota
// solo gestiona cuentas, sesiones y amistades, los mensajes nunca pasan por aqui
// en todas las operaciones el usuario se saca del token, nunca de un parametro, para que nadie actue en nombre de otro
public final class ServidorImpl extends UnicastRemoteObject implements IServidor, java.rmi.server.Unreferenced {

    // intentos de login fallidos seguidos antes de bloquear el usuario un rato (contra fuerza bruta)
    private static final int MAX_FALLOS = 5;
    private static final long BLOQUEO_MS = 30_000;
    private static final long PERIODO_PING_S = 10;

    private final BaseDatos bd;
    private final GestorSesiones sesiones;

    // cerrojo para los cambios de estado (conectar, desconectar, amistades)
    // si no, dos amigos que se conectan a la vez podrian recibir claves de canal distintas
    private final Object estado = new Object();

    // usuario -> numero de fallos seguidos e instante hasta el que esta bloqueado
    private final Map<String, Integer> fallos = new HashMap<>();
    private final Map<String, Long> bloqueados = new HashMap<>();

    // sal fija para calcular un hash aunque el usuario no exista, asi el login tarda lo mismo
    // y no se puede saber por el tiempo de respuesta si un usuario existe
    private final String salFalsa = Seguridad.generarSal();

    // modo escenario (a): sin clave de acceso + no hay amistad + notificar a TODOS los conectados (no solo amigos)
    private final boolean modoSinAmistad;

    // constructor obligatorio que llama a super() para exportar el objeto
    public ServidorImpl(BaseDatos bd) throws RemoteException {
        this(bd, false);
    }

    public ServidorImpl(BaseDatos bd, boolean modoSinAmistad) throws RemoteException {
        super();
        this.bd = bd;
        this.modoSinAmistad = modoSinAmistad;
        this.sesiones = new GestorSesiones(this::cerrarSesion);

        // hilo que hace ping a todos los clientes cada poco para detectar los que se han caido sin logout
        ScheduledExecutorService hiloPing = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ping-clientes");
            t.setDaemon(true);
            return t;
        });
        hiloPing.scheduleAtFixedRate(this::comprobarClientes, PERIODO_PING_S, PERIODO_PING_S, TimeUnit.SECONDS);
    }

    @Override
    public void registrar(String usuario, char[] clave) throws ExcepcionChat {
        try {
            String nombre = Seguridad.normalizarNombre(usuario);
            if (nombre == null) {
                throw new ExcepcionChat("Nombre no valido: de 3 a 20 caracteres, solo letras, numeros y _");
            }
            if (!Seguridad.esClaveValida(clave)) {
                throw new ExcepcionChat("La clave debe tener entre " + Seguridad.CLAVE_MIN + " y "
                        + Seguridad.CLAVE_MAX + " caracteres");
            }
            String sal = Seguridad.generarSal();
            if (!bd.registrarUsuario(nombre, Seguridad.hash(clave, sal), sal)) {
                throw new ExcepcionChat("Ese nombre de usuario ya existe");
            }
            System.out.println("Registrado el usuario " + nombre);
        } catch (SQLException e) {
            throw errorInterno(e);
        } finally {
            Seguridad.borrar(clave);
        }
    }

    @Override
    public String login(String usuario, char[] clave, ICliente cliente, IPeer peer) throws ExcepcionChat {
        try {
            return loginInterno(usuario, clave, cliente, peer, true).token();
        } finally {
            Seguridad.borrar(clave);
        }
    }

    @Override
    public com.daniel.compartido.ResultadoLogin loginDetallado(String usuario, char[] clave, ICliente cliente, IPeer peer)
            throws ExcepcionChat {
        try {
            return loginInterno(usuario, clave, cliente, peer, true);
        } finally {
            Seguridad.borrar(clave);
        }
    }

    @Override
    public void registrarSinClave(String usuario) throws ExcepcionChat {
        if (!modoSinAmistad) {
            throw new ExcepcionChat("Este servidor exige clave; usa registrar(usuario, clave)");
        }
        try {
            String nombre = Seguridad.normalizarNombre(usuario);
            if (nombre == null) {
                throw new ExcepcionChat("Nombre no valido: de 3 a 20 caracteres, solo letras, numeros y _");
            }
            String sal = Seguridad.generarSal();
            // no hay clave de acceso en escenario (a); guardamos un hash de algo aleatorio que nunca se usa
            if (!bd.registrarUsuario(nombre, Seguridad.hash(Seguridad.generarToken().toCharArray(), sal), sal)) {
                throw new ExcepcionChat("Ese nombre de usuario ya existe");
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public com.daniel.compartido.ResultadoLogin loginSinClave(String usuario, ICliente cliente, IPeer peer)
            throws ExcepcionChat {
        if (!modoSinAmistad) {
            throw new ExcepcionChat("Este servidor exige clave; usa login(usuario, clave, ...)");
        }
        String nombre = Seguridad.normalizarNombre(usuario);
        if (nombre == null || cliente == null || peer == null) {
            throw new ExcepcionChat("Usuario no valido");
        }
        return loginInterno(nombre, null, cliente, peer, false);
    }

    @Override
    public java.util.List<String> getOnline(String token) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        synchronized (estado) {
            java.util.List<String> nombres = new java.util.ArrayList<>();
            try {
                for (Sesion s : sesionesANotificar(sesion)) {
                    nombres.add(s.getUsuario());
                }
            } catch (SQLException e) {
                throw errorInterno(e);
            }
            java.util.Collections.sort(nombres);
            return nombres;
        }
    }

    // logica comun de conexion; si verificarClave=false no se comprueba clave (escenario a)
    private com.daniel.compartido.ResultadoLogin loginInterno(String usuario, char[] clave, ICliente cliente,
                                                              IPeer peer, boolean verificarClave) throws ExcepcionChat {
        try {
            String nombre = Seguridad.normalizarNombre(usuario);
            if (nombre == null || cliente == null || peer == null || (verificarClave && clave == null)) {
                throw new ExcepcionChat("Usuario o contraseña incorrectos");
            }
            comprobarBloqueo(nombre);

            if (verificarClave) {
                // comprobamos la clave fuera del cerrojo porque el hash tarda y no queremos parar al resto
                BaseDatos.Credenciales cred = bd.getCredenciales(nombre);
                boolean correcta;
                if (cred != null) {
                    correcta = Seguridad.comprobarClave(clave, cred.hash(), cred.sal());
                } else {
                    Seguridad.hash(clave, salFalsa); // solo para gastar el mismo tiempo
                    correcta = false;
                }
                if (!correcta) {
                    anotarFallo(nombre);
                    throw new ExcepcionChat("Usuario o contraseña incorrectos");
                }
            } else if (!bd.existeUsuario(nombre)) {
                throw new ExcepcionChat("Usuario no valido");
            }
            limpiarFallos(nombre);

            // si ya hay una sesion abierta miramos si ese cliente sigue vivo, si no la cerramos
            Sesion anterior = sesiones.porUsuario(nombre);
            if (anterior != null) {
                if (sigueVivo(anterior)) {
                    throw new ExcepcionChat("Ya hay una sesion abierta con ese usuario");
                }
                cerrarSesion(anterior);
            }

            synchronized (estado) {
                Sesion sesion = sesiones.crear(nombre, cliente, peer);
                if (sesion == null) {
                    throw new ExcepcionChat("Ya hay una sesion abierta con ese usuario");
                }

                java.util.List<Sesion> otros = sesionesANotificar(sesion); // resto
                java.util.List<Pareja> pares = new java.util.ArrayList<>();
                for (Sesion otra : otros) {
                    pares.add(new Pareja(otra, Seguridad.generarToken())); // claveCanal nueva por pareja
                }

                // ---- ORDEN ESTRICTO ----
                // (1) EN PRIMER LUGAR: notificar al RESTO que hay un nuevo cliente...
                java.util.List<java.util.concurrent.Future<?>> fs1 = new java.util.ArrayList<>();
                for (Pareja p : pares) {
                    String nombreNuevo = sesion.getUsuario();
                    IPeer peerNuevo = sesion.getPeer();
                    fs1.add(p.otra().avisarYEsperar(c -> c.amigoConectado(nombreNuevo, peerNuevo, p.claveCanal())));
                }
                esperar(fs1);

                // (2) POR OTRO LADO: informar al RECIEN CONECTADO de quien esta en linea...
                java.util.List<java.util.concurrent.Future<?>> fs2 = new java.util.ArrayList<>();
                java.util.List<String> online = new java.util.ArrayList<>();
                for (Pareja p : pares) {
                    String nombreOtro = p.otra().getUsuario();
                    IPeer peerOtro = p.otra().getPeer();
                    online.add(nombreOtro);
                    fs2.add(sesion.avisarYEsperar(c -> c.amigoConectado(nombreOtro, peerOtro, p.claveCanal())));
                }
                esperar(fs2);

                java.util.List<String> pendientes = modoSinAmistad
                        ? java.util.List.of()
                        : bd.getSolicitudesPendientes(sesion.getUsuario());
                java.util.Collections.sort(online);

                System.out.println("Conectado " + nombre);
                return new com.daniel.compartido.ResultadoLogin(
                        sesion.getToken(), online, pendientes, !modoSinAmistad);
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void logout(String token) throws ExcepcionChat {
        cerrarSesion(comprobarToken(token));
    }

    @Override
    public void cambiarClave(String token, char[] claveActual, char[] claveNueva) throws ExcepcionChat {
        try {
            Sesion sesion = comprobarToken(token);
            if (!Seguridad.esClaveValida(claveNueva)) {
                throw new ExcepcionChat("La clave debe tener entre " + Seguridad.CLAVE_MIN + " y "
                        + Seguridad.CLAVE_MAX + " caracteres");
            }
            // pedimos la clave actual para que alguien que encuentre la sesion abierta no pueda cambiarla
            BaseDatos.Credenciales cred = bd.getCredenciales(sesion.getUsuario());
            if (cred == null || claveActual == null
                    || !Seguridad.comprobarClave(claveActual, cred.hash(), cred.sal())) {
                throw new ExcepcionChat("La clave actual no es correcta");
            }
            String sal = Seguridad.generarSal();
            bd.actualizarClave(sesion.getUsuario(), Seguridad.hash(claveNueva, sal), sal);
            System.out.println(sesion.getUsuario() + " ha cambiado su clave");
        } catch (SQLException e) {
            throw errorInterno(e);
        } finally {
            Seguridad.borrar(claveActual);
            Seguridad.borrar(claveNueva);
        }
    }

    @Override
    public void solicitarAmistad(String token, String destino) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String yo = sesion.getUsuario();
        String otro = comprobarNombre(destino);
        try {
            synchronized (estado) {
                if (otro.equals(yo)) {
                    throw new ExcepcionChat("No puedes enviarte una solicitud a ti mismo");
                }
                if (!bd.existeUsuario(otro)) {
                    throw new ExcepcionChat("No existe el usuario " + otro);
                }
                if (bd.sonAmigos(yo, otro)) {
                    throw new ExcepcionChat("Ya eres amigo de " + otro);
                }
                if (bd.existeSolicitud(otro, yo)) {
                    throw new ExcepcionChat(otro + " ya te ha enviado una solicitud, aceptala");
                }
                if (!bd.anadirSolicitud(yo, otro)) {
                    throw new ExcepcionChat("Ya le habias enviado una solicitud a " + otro);
                }
                // si esta conectado se lo decimos ya, si no la vera al hacer login
                Sesion sesionOtro = sesiones.porUsuario(otro);
                if (sesionOtro != null) {
                    sesionOtro.avisar(c -> c.nuevaSolicitud(yo));
                }
                System.out.println("Solicitud de amistad de " + yo + " a " + otro);
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void responderSolicitud(String token, String origen, boolean aceptar) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String yo = sesion.getUsuario();
        String otro = comprobarNombre(origen);
        try {
            synchronized (estado) {
                // solo se puede responder a una solicitud que exista y vaya dirigida a uno mismo
                if (!aceptar) {
                    if (!bd.eliminarSolicitud(otro, yo)) {
                        throw new ExcepcionChat("No tienes ninguna solicitud de " + otro);
                    }
                    System.out.println(yo + " rechaza la solicitud de " + otro);
                    return;
                }
                if (!bd.aceptarSolicitud(otro, yo)) {
                    throw new ExcepcionChat("No tienes ninguna solicitud de " + otro);
                }
                sesion.avisar(c -> c.nuevoAmigo(otro));
                Sesion sesionOtro = sesiones.porUsuario(otro);
                if (sesionOtro != null) {
                    sesionOtro.avisar(c -> c.nuevoAmigo(yo));
                    conectarPareja(sesion, sesionOtro);
                }
                System.out.println(yo + " y " + otro + " ahora son amigos");
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public List<String> getSolicitudesPendientes(String token) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        try {
            return bd.getSolicitudesPendientes(sesion.getUsuario());
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public List<String> getAmigos(String token) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        try {
            return bd.getAmigos(sesion.getUsuario());
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void eliminarAmigo(String token, String amigo) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String yo = sesion.getUsuario();
        String otro = comprobarNombre(amigo);
        try {
            synchronized (estado) {
                if (!bd.eliminarAmistad(yo, otro)) {
                    throw new ExcepcionChat("No eres amigo de " + otro);
                }
                // los dos tienen que olvidar la clave de canal para no aceptar mas mensajes
                sesion.avisar(c -> c.amistadEliminada(otro));
                Sesion sesionOtro = sesiones.porUsuario(otro);
                if (sesionOtro != null) {
                    sesionOtro.avisar(c -> c.amistadEliminada(yo));
                }
                System.out.println(yo + " y " + otro + " ya no son amigos");
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    // genera una clave de canal nueva para la pareja y se la da a los dos junto con el peer del otro
    // se llama siempre con el cerrojo estado cogido; ORDEN: resto (b) primero, luego el otro (a)
    private void conectarPareja(Sesion a, Sesion b) {
        String claveCanal = Seguridad.generarToken();
        String nombreA = a.getUsuario();
        String nombreB = b.getUsuario();
        IPeer peerA = a.getPeer();
        IPeer peerB = b.getPeer();
        esperar(java.util.List.of(b.avisarYEsperar(c -> c.amigoConectado(nombreA, peerA, claveCanal))));
        esperar(java.util.List.of(a.avisarYEsperar(c -> c.amigoConectado(nombreB, peerB, claveCanal))));
    }

    // cierra la sesion y avisa al resto conectado, se usa en logout, si falla un callback o si no responde al ping
    private void cerrarSesion(Sesion sesion) {
        synchronized (estado) {
            if (!sesiones.eliminar(sesion)) {
                return; // ya estaba cerrada
            }
            String nombre = sesion.getUsuario();
            try {
                for (Sesion otra : sesionesANotificar(sesion)) {
                    otra.avisar(c -> c.amigoDesconectado(nombre));
                }
            } catch (SQLException e) {
                System.err.println("Error de BD al desconectar a " + nombre + ": " + e.getMessage());
            }
            System.out.println("Desconectado " + nombre);
        }
    }

    // quienes se deben avisar de los cambios de 'self': todos los demas conectados en modoSinAmistad, o solo amigos
    private java.util.List<Sesion> sesionesANotificar(Sesion self) throws SQLException {
        java.util.List<Sesion> res = new java.util.ArrayList<>();
        if (modoSinAmistad) {
            for (Sesion s : sesiones.todas()) {
                if (s != self) {
                    res.add(s);
                }
            }
        } else {
            for (String amigo : bd.getAmigos(self.getUsuario())) {
                Sesion o = sesiones.porUsuario(amigo);
                if (o != null && o != self) {
                    res.add(o);
                }
            }
        }
        return res;
    }

    // espera (con timeout) a que se hayan entregado los callbacks; ignora fallos porque 'alFallar' cierra la sesion
    private static void esperar(java.util.List<java.util.concurrent.Future<?>> futures) {
        for (java.util.concurrent.Future<?> f : futures) {
            try {
                f.get(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) {
                // un cliente caido no bloquea a los demas
            }
        }
    }

    // una sesion emparejada con su claveCanal para la fase de notificacion ordenada
    private record Pareja(Sesion otra, String claveCanal) {
    }

    // RMI: ya no quedan referencias remotas a este objeto -> cerrar todas las sesiones
    @Override
    public void unreferenced() {
        System.out.println("ServidorChat sin referencias remotas; cierro sesiones");
        cerrarTodasSesiones();
    }

    public void cerrarTodasSesiones() {
        for (Sesion s : sesiones.todas()) {
            cerrarSesion(s);
        }
    }

    // ejecutado por el hilo de ping, cierra las sesiones de los clientes que no responden
    private void comprobarClientes() {
        for (Sesion sesion : sesiones.todas()) {
            if (!sigueVivo(sesion)) {
                System.out.println(sesion.getUsuario() + " no responde al ping");
                cerrarSesion(sesion);
            }
        }
    }

    private boolean sigueVivo(Sesion sesion) {
        try {
            sesion.getCliente().ping();
            return true;
        } catch (RemoteException | RuntimeException e) {
            return false;
        }
    }

    // devuelve la sesion del token o lanza excepcion, es la comprobacion de autorizacion de todas las operaciones
    private Sesion comprobarToken(String token) throws ExcepcionChat {
        Sesion sesion = sesiones.porToken(token);
        if (sesion == null) {
            throw new ExcepcionChat("Sesion no valida, vuelve a iniciar sesion");
        }
        return sesion;
    }

    private String comprobarNombre(String nombre) throws ExcepcionChat {
        String normalizado = Seguridad.normalizarNombre(nombre);
        if (normalizado == null) {
            throw new ExcepcionChat("Nombre de usuario no valido");
        }
        return normalizado;
    }

    private void comprobarBloqueo(String nombre) throws ExcepcionChat {
        synchronized (fallos) {
            Long hasta = bloqueados.get(nombre);
            if (hasta != null && System.currentTimeMillis() < hasta) {
                throw new ExcepcionChat("Demasiados intentos fallidos, espera unos segundos");
            }
        }
    }

    private void anotarFallo(String nombre) {
        synchronized (fallos) {
            int n = fallos.merge(nombre, 1, Integer::sum);
            if (n >= MAX_FALLOS) {
                bloqueados.put(nombre, System.currentTimeMillis() + BLOQUEO_MS);
                fallos.remove(nombre);
                System.out.println("Bloqueado temporalmente el login de " + nombre);
            }
        }
    }

    private void limpiarFallos(String nombre) {
        synchronized (fallos) {
            fallos.remove(nombre);
            bloqueados.remove(nombre);
        }
    }

    // los errores de bd se muestran en el servidor pero al cliente no le damos detalles
    private ExcepcionChat errorInterno(SQLException e) {
        System.err.println("Error de BD: " + e.getMessage());
        return new ExcepcionChat("Error interno del servidor");
    }

    // ---------------- grupos de amistad con nombre ----------------

    @Override
    public long crearGrupo(String token, String nombre) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String g = normalizarGrupo(nombre);
        try {
            synchronized (estado) {
                long id = bd.crearGrupo(sesion.getUsuario(), g);
                if (id < 0) {
                    throw new ExcepcionChat("Ya tienes un grupo llamado " + g);
                }
                return id;
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void eliminarGrupo(String token, long grupo) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        try {
            synchronized (estado) {
                if (!bd.eliminarGrupo(sesion.getUsuario(), grupo)) {
                    throw new ExcepcionChat("No existe ese grupo");
                }
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public List<com.daniel.compartido.Grupo> getGrupos(String token) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        try {
            return bd.getGrupos(sesion.getUsuario());
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public List<String> getMiembrosGrupo(String token, long grupo) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        try {
            exigirPropietario(sesion.getUsuario(), grupo);
            return bd.getMiembrosGrupo(grupo);
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void anadirMiembroGrupo(String token, long grupo, String usuario) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String otro = comprobarNombre(usuario);
        try {
            synchronized (estado) {
                exigirPropietario(sesion.getUsuario(), grupo);
                if (!bd.existeUsuario(otro)) {
                    throw new ExcepcionChat("No existe el usuario " + otro);
                }
                // NO crea amistad; solo anade al grupo privado
                if (!bd.anadirMiembroGrupo(grupo, otro)) {
                    throw new ExcepcionChat(otro + " ya esta en el grupo");
                }
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    @Override
    public void quitarMiembroGrupo(String token, long grupo, String usuario) throws ExcepcionChat {
        Sesion sesion = comprobarToken(token);
        String otro = comprobarNombre(usuario);
        try {
            synchronized (estado) {
                exigirPropietario(sesion.getUsuario(), grupo);
                if (!bd.quitarMiembroGrupo(grupo, otro)) {
                    throw new ExcepcionChat(otro + " no esta en el grupo");
                }
            }
        } catch (SQLException e) {
            throw errorInterno(e);
        }
    }

    private void exigirPropietario(String propietario, long grupo) throws SQLException, ExcepcionChat {
        if (!bd.esPropietarioGrupo(propietario, grupo)) {
            throw new ExcepcionChat("No existe ese grupo");
        }
    }

    private static String normalizarGrupo(String nombre) throws ExcepcionChat {
        if (nombre == null) {
            throw new ExcepcionChat("Nombre de grupo no valido");
        }
        String g = nombre.trim();
        if (g.isEmpty() || g.length() > 50) {
            throw new ExcepcionChat("Nombre de grupo no valido (1..50 caracteres)");
        }
        return g;
    }
}
