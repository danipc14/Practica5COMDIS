package com.daniel.cliente;

import com.daniel.cliente.gui.VentanaLogin;
import com.daniel.cliente.gui.VentanaPrincipal;
import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.ICliente;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.IServidor;
import com.daniel.compartido.Mensaje;

import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.rmi.RemoteException;
import java.rmi.Naming;
import java.rmi.server.UnicastRemoteObject;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class Cliente {

    public static final int PUERTO_CLIENTE_DEFECTO = 0;

    // timeout de RMI para callbacks/peer, no colgar nunca
    public static final int RESPONSE_TIMEOUT_MS = 5000;

    // filtro de deserializacion para no recibir objetos enormes/maliciosos
    public static final String SERIAL_FILTER =
            "maxdepth=20;maxrefs=1000;maxarray=10000;maxbytes=100000";

    private final IServidor servidor;

    private ClienteImpl callback;   // objeto remoto que implementa ICliente
    private PeerImpl peer;          // objeto remoto que implementa IPeer
    private GestorConversacion gestor;
    private VentanaPrincipal ventana;

    private volatile String usuario;
    private volatile String token;

    // averigua que ip de esta maquina se usa para llegar al servidor, asi no hay que escribirla
    // un socket udp con connect no envia nada, solo hace que el sistema elija la interfaz de red de salida
    private static String detectarMiIp(String hostServidor, int puerto) {
        try (java.net.DatagramSocket s = new java.net.DatagramSocket()) {
            s.connect(java.net.InetAddress.getByName(hostServidor), puerto);
            java.net.InetAddress local = s.getLocalAddress();
            return local.isAnyLocalAddress() ? null : local.getHostAddress();
        } catch (Exception e) {
            return null; // no se pudo detectar, rmi usara la que elija por defecto
        }
    }

    public Cliente(IServidor servidor, int puertoCliente) throws RemoteException {
        this.servidor = servidor;
        this.callback = new ClienteImpl(this, puertoCliente);
        this.peer = new PeerImpl(this, puertoCliente);
    }

    // ------------------------------------------------------------------
    // arranque
    // ------------------------------------------------------------------

    public static void main(String[] args) throws Exception {
        // ip del servidor: por argumento o preguntando por terminal como en la practica 4
        String host;
        if (args.length > 0 && !args[0].isBlank()) {
            host = args[0];
        } else {
            System.out.print("IP del servidor (Enter = localhost): ");
            java.util.Scanner sc = new java.util.Scanner(System.in);
            // si no hay entrada (por ejemplo lanzado sin terminal) usamos localhost
            host = sc.hasNextLine() ? sc.nextLine().trim() : "";
            if (host.isEmpty()) host = "localhost";
        }
        int puertoRegistro = args.length > 1 ? Integer.parseInt(args[1]) : IServidor.PUERTO_REGISTRO;

        // nuestra propia ip va dentro de los stubs que reciben el servidor (callbacks) y los amigos (p2p)
        // si no se pone, en ubuntu sale 127.0.1.1 y desde otra maquina no nos llegan avisos ni mensajes
        String miIp = (args.length > 2 && !args[2].isBlank()) ? args[2] : detectarMiIp(host, puertoRegistro);
        if (miIp != null) {
            System.setProperty("java.rmi.server.hostname", miIp);
            System.out.println("Esta maquina se anuncia como " + miIp);
        }
        int puertoCliente = args.length > 3 ? Integer.parseInt(args[3]) : PUERTO_CLIENTE_DEFECTO;

        // robustez + seguridad de transporte RMI
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", Integer.toString(RESPONSE_TIMEOUT_MS));
        System.setProperty("jdk.serialFilter", SERIAL_FILTER);

        // 1) registro rmi
        // construimos la url rmi://host:puerto/nombre y buscamos el objeto en el registro con naming.lookup
        String url = "rmi://" + host + ":" + puertoRegistro + "/" + IServidor.NOMBRE_SERVICIO;
        // 2) lookup del servidor, cast a la interfaz y nunca a la implementacion
        IServidor servidor = (IServidor) Naming.lookup(url);

        // 3) nuestros objetos remotos (ya exportados en el constructor)
        Cliente cliente = new Cliente(servidor, puertoCliente);

        // 4) logout + unexport al salir
        Runtime.getRuntime().addShutdownHook(new Thread(cliente::cerrar, "cliente-shutdown"));

        if (args.length >= 6 && !args[4].isBlank()) {
            // modo directo sin GUI de login
            cliente.login(args[4], args[5].toCharArray());
            cliente.abrirVentanaPrincipal();
        } else {
            // 5) abrir el login (lo implementa la Persona A); ella llamara a cliente.login(...)
            //    y luego a cliente.abrirVentanaPrincipal()
            SwingUtilities.invokeLater(() -> {
                try {
                    // Persona A: login + registro; llama cliente.login(...) -> cliente.abrirVentanaPrincipal()
                    new VentanaLogin(cliente);
                } catch (Exception e) {
                    System.err.println("No se pudo abrir el login: " + e.getMessage());
                    cliente.abrirVentanaPrincipal(); // respaldo
                }
            });
        }
    }

    // ------------------------------------------------------------------
    // accesores para ClienteImpl / PeerImpl / GUI
    // ------------------------------------------------------------------

    public String getUsuario() {
        return usuario;
    }

    public boolean haySesion() {
        return token != null;
    }

    public GestorConversacion getGestor() {
        return gestor;
    }

    /** el peer exportado que compartimos con los amigos para P2P */
    public IPeer getPeer() {
        return peer;
    }

    // ------------------------------------------------------------------
    // cuenta (Persona A usa sus dialogos; esto son los metodos remotos)
    // ------------------------------------------------------------------

    /** dar de alta un usuario nuevo (nombre + clave). No inicia sesion. */
    public void registrar(String usuario, char[] clave) throws RemoteException, ExcepcionChat {
        try {
            servidor.registrar(usuario, clave);
        } finally {
            borrar(clave);
        }
    }

    /**
     * Inicia sesion. Prepara {@link #getGestor()} ANTES de llamar al servidor para no
     * perder callbacks {@code amigoConectado} que el servidor manda en cuanto nos da el token.
     * Devuelve el token de sesion. Limpia la clave en memoria.
     */
    public String login(String usuario, char[] clave) throws RemoteException, ExcepcionChat {
        String nombre = normalizar(usuario);
        // estado preparado antes del callback asincrono
        this.usuario = nombre;
        this.gestor = new GestorConversacion(nombre);
        try {
            String nuevoToken = servidor.login(nombre, clave, callback, peer);
            this.token = nuevoToken;
            return nuevoToken;
        } catch (RemoteException | ExcepcionChat e) {
            this.usuario = null;
            this.gestor = null;
            this.token = null;
            throw e;
        } finally {
            borrar(clave);
        }
    }

    /** cambia mi clave de acceso (pide la actual para confirmar). Limpia ambos arrays. */
    public void cambiarClave(char[] claveActual, char[] claveNueva) throws RemoteException, ExcepcionChat {
        exigirSesion();
        try {
            servidor.cambiarClave(token, claveActual, claveNueva);
        } finally {
            borrar(claveActual);
            borrar(claveNueva);
        }
    }

    /** cierra sesion (avisa a amigos) y des-exporta objetos. Idempotente. */
    public synchronized void cerrar() {
        cerrarSesion();
        try {
            if (callback != null) {
                UnicastRemoteObject.unexportObject(callback, true);
            }
        } catch (Exception ignored) {
        }
        try {
            if (peer != null) {
                UnicastRemoteObject.unexportObject(peer, true);
            }
        } catch (Exception ignored) {
        }
        callback = null;
        peer = null;
    }

    /** solo cierra la sesion remota, sin des-exportar (para volver a hacer login). */
    public synchronized void cerrarSesion() {
        String t = token;
        token = null;
        gestor = null;
        usuario = null;
        if (t != null) {
            try {
                servidor.logout(t);
            } catch (Exception ignored) {
                // al cerrar, si el servidor ya no esta no hay nada mas que hacer
            }
        }
    }

    // ------------------------------------------------------------------
    // amistad (delega en IServidor; la parte visual es de la Persona A)
    // ------------------------------------------------------------------

    public void solicitarAmistad(String destino) throws RemoteException, ExcepcionChat {
        exigirSesion();
        servidor.solicitarAmistad(token, destino);
    }

    public void responderSolicitud(String origen, boolean aceptar) throws RemoteException, ExcepcionChat {
        exigirSesion();
        servidor.responderSolicitud(token, origen, aceptar);
    }

    public List<String> getSolicitudesPendientes() throws RemoteException, ExcepcionChat {
        exigirSesion();
        return servidor.getSolicitudesPendientes(token);
    }

    public List<String> getAmigos() throws RemoteException, ExcepcionChat {
        exigirSesion();
        return servidor.getAmigos(token);
    }

    public void eliminarAmigo(String amigo) throws RemoteException, ExcepcionChat {
        exigirSesion();
        servidor.eliminarAmigo(token, amigo);
    }

    // ------------------------------------------------------------------
    // notificaciones -> GUI (EDT)
    // ------------------------------------------------------------------

    /** abre la ventana principal en el EDT */
    public void abrirVentanaPrincipal() {
        SwingUtilities.invokeLater(() -> {
            ventana = new VentanaPrincipal(this);
            ventana.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            ventana.setVisible(true);
        });
    }

    /** mensaje P2P recibido -> panel de chat */
    public void notificarMensajeRecibido(Mensaje m) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.mensajeRecibido(m));
        }
    }

    /** cambio de presencia/amistad -> refrescar lista */
    public void actualizarPresencia() {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(v::refrescarAmigos);
        }
    }

    // aviso para el usuario en la barra de estado (lo llama ClienteImpl desde el hilo rmi, por eso invokeLater)
    public void avisar(String texto) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.mostrarAviso(texto));
        }
    }

    /** solicitud de amistad nueva -> avisar (panel de la Persona A / estado) */
    public void solicitudNueva(String origen) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.solicitudNueva(origen));
        }
    }

    // ------------------------------------------------------------------

    private void exigirSesion() throws ExcepcionChat {
        if (token == null) {
            throw new ExcepcionChat("Sesion no valida, vuelve a iniciar sesion");
        }
    }

    private static String normalizar(String usuario) {
        if (usuario == null) {
            return null;
        }
        return usuario.trim().toLowerCase(Locale.ROOT);
    }

    /** sobreescribe la clave en memoria */
    public static void borrar(char[] clave) {
        if (clave != null) {
            Arrays.fill(clave, '\0');
        }
    }
}
