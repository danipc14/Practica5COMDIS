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

// clase principal del cliente, hace de intermediario entre las ventanas y el servidor
// guarda el stub del servidor, el token y los dos objetos remotos del cliente (callback y peer)
public class Cliente {

    public static final int PUERTO_CLIENTE_DEFECTO = 0;

    // timeout de las llamadas rmi, para no quedarnos colgados si el otro no responde
    public static final int RESPONSE_TIMEOUT_MS = 5000;

    // limites a lo que se deserializa, para que no nos manden objetos enormes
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

    // crea y exporta los dos objetos remotos del cliente
    public Cliente(IServidor servidor, int puertoCliente) throws RemoteException {
        this.servidor = servidor;
        this.callback = new ClienteImpl(this, puertoCliente);
        this.peer = new PeerImpl(this, puertoCliente);
    }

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

        // timeout y filtro de deserializacion para las llamadas rmi
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", Integer.toString(RESPONSE_TIMEOUT_MS));
        System.setProperty("jdk.serialFilter", SERIAL_FILTER);

        // construimos la url rmi://host:puerto/nombre y buscamos el servidor en el registro con naming.lookup
        String url = "rmi://" + host + ":" + puertoRegistro + "/" + IServidor.NOMBRE_SERVICIO;
        // cast a la interfaz y nunca a la implementacion
        IServidor servidor = (IServidor) Naming.lookup(url);

        // creamos el cliente, que exporta sus objetos remotos
        Cliente cliente = new Cliente(servidor, puertoCliente);

        // al salir hacemos logout y desexportamos los objetos
        Runtime.getRuntime().addShutdownHook(new Thread(cliente::cerrar, "cliente-shutdown"));

        if (args.length >= 6 && !args[4].isBlank()) {
            // con usuario y clave por argumento entramos directamente sin la ventana de login
            cliente.login(args[4], args[5].toCharArray());
            cliente.abrirVentanaPrincipal();
        } else {
            // abrimos la ventana de login, que llamara a login y despues a abrirVentanaPrincipal
            SwingUtilities.invokeLater(() -> {
                try {
                    new VentanaLogin(cliente);
                } catch (Exception e) {
                    System.err.println("No se pudo abrir el login: " + e.getMessage());
                    cliente.abrirVentanaPrincipal(); // respaldo
                }
            });
        }
    }

    public String getUsuario() {
        return usuario;
    }

    public boolean haySesion() {
        return token != null;
    }

    public GestorConversacion getGestor() {
        return gestor;
    }

    // el peer que el servidor reparte a nuestros amigos
    public IPeer getPeer() {
        return peer;
    }

    // da de alta un usuario nuevo, no inicia sesion
    public void registrar(String usuario, char[] clave) throws RemoteException, ExcepcionChat {
        try {
            servidor.registrar(usuario, clave);
        } finally {
            borrar(clave);
        }
    }

    // inicia sesion y guarda el token, pasa al servidor nuestro callback y nuestro peer
    // el gestor se crea antes de llamar al servidor para no perder los amigoConectado que llegan durante el login
    public String login(String usuario, char[] clave) throws RemoteException, ExcepcionChat {
        String nombre = normalizar(usuario);
        this.usuario = nombre;
        this.gestor = new GestorConversacion(nombre);
        try {
            String nuevoToken = servidor.login(nombre, clave, callback, peer);
            this.token = nuevoToken;
            return nuevoToken;
        } catch (RemoteException | ExcepcionChat e) {
            // si falla deshacemos lo preparado
            this.usuario = null;
            this.gestor = null;
            this.token = null;
            throw e;
        } finally {
            borrar(clave);
        }
    }

    // cambia la clave, pide la actual para confirmar
    public void cambiarClave(char[] claveActual, char[] claveNueva) throws RemoteException, ExcepcionChat {
        exigirSesion();
        try {
            servidor.cambiarClave(token, claveActual, claveNueva);
        } finally {
            borrar(claveActual);
            borrar(claveNueva);
        }
    }

    // cierra la sesion y desexporta los objetos remotos, se usa al salir del programa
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

    // solo hace logout en el servidor, sin desexportar los objetos
    public synchronized void cerrarSesion() {
        String t = token;
        token = null;
        gestor = null;
        usuario = null;
        if (t != null) {
            try {
                servidor.logout(t);
            } catch (Exception ignored) {
                // si el servidor ya no esta no hay nada mas que hacer
            }
        }
    }

    // operaciones de amistad, todas llaman al servidor anadiendo el token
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

    // avisos para la ventana, llegan desde hilos rmi y por eso se pasan al hilo de swing con invokeLater

    // abre la ventana principal
    public void abrirVentanaPrincipal() {
        SwingUtilities.invokeLater(() -> {
            ventana = new VentanaPrincipal(this);
            ventana.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            ventana.setVisible(true);
        });
    }

    // ha llegado un mensaje, lo mostramos en el chat
    public void notificarMensajeRecibido(Mensaje m) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.mensajeRecibido(m));
        }
    }

    // ha cambiado la presencia o la amistad de alguien, refrescamos la lista de amigos
    public void actualizarPresencia() {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(v::refrescarAmigos);
        }
    }

    // muestra un aviso en la barra de estado
    public void avisar(String texto) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.mostrarAviso(texto));
        }
    }

    // ha llegado una solicitud de amistad nueva
    public void solicitudNueva(String origen) {
        VentanaPrincipal v = ventana;
        if (v != null) {
            SwingUtilities.invokeLater(() -> v.solicitudNueva(origen));
        }
    }

    // lanza excepcion si todavia no se ha iniciado sesion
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

    // sobreescribe la clave en memoria cuando ya no la necesitamos
    public static void borrar(char[] clave) {
        if (clave != null) {
            Arrays.fill(clave, '\0');
        }
    }
}
