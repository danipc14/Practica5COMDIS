package com.daniel.compartido;

import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.List;

// interfaz remota del servidor, solo gestiona cuentas, sesiones y amistades
// los mensajes de chat nunca pasan por aqui, van de peer a peer con IPeer
public interface IServidor extends Remote {

    // nombre con el que se publica el servidor en el registro rmi
    String NOMBRE_SERVICIO = "ServidorChat";

    // puerto por defecto del registro rmi
    int PUERTO_REGISTRO = 1099;

    // da de alta un usuario nuevo, falla si el nombre ya existe o no es valido
    void registrar(String usuario, char[] clave) throws RemoteException, ExcepcionChat;

    // inicia sesion y devuelve el token que hay que pasar en el resto de operaciones
    // cliente es el callback privado (solo lo conoce el servidor) y peer lo que se reparte a los amigos
    String login(String usuario, char[] clave, ICliente cliente, IPeer peer) throws RemoteException, ExcepcionChat;

    // igual que login, pero ademas devuelve snapshot (online + pendientes + soloAmigos); login sigue intacto
    ResultadoLogin loginDetallado(String usuario, char[] clave, ICliente cliente, IPeer peer) throws RemoteException, ExcepcionChat;

    // ESCENARIO (a): si el servidor arranca en modoSinAmistad, da de alta sin clave...
    void registrarSinClave(String usuario) throws RemoteException, ExcepcionChat;

    // ...y permite entrar sin clave (solo valido en modoSinAmistad; notifica a TODOS los conectados, no solo amigos)
    ResultadoLogin loginSinClave(String usuario, ICliente cliente, IPeer peer) throws RemoteException, ExcepcionChat;

    // usuarios conectados en este instante visibles para el que llama (todos en modoSinAmistad; amigos si no)
    java.util.List<String> getOnline(String token) throws RemoteException, ExcepcionChat;

    // cierra la sesion y avisa a los amigos conectados
    void logout(String token) throws RemoteException, ExcepcionChat;

    // cambia la clave del usuario de la sesion, pide la actual para confirmar
    void cambiarClave(String token, char[] claveActual, char[] claveNueva) throws RemoteException, ExcepcionChat;

    // envia una solicitud de amistad, aunque el destino no este conectado se guarda en la bd
    void solicitarAmistad(String token, String destino) throws RemoteException, ExcepcionChat;

    // acepta o rechaza una solicitud pendiente del usuario de la sesion
    void responderSolicitud(String token, String origen, boolean aceptar) throws RemoteException, ExcepcionChat;

    // nombres de los usuarios que le han mandado solicitud al usuario de la sesion
    List<String> getSolicitudesPendientes(String token) throws RemoteException, ExcepcionChat;

    // todos los amigos del usuario, conectados o no
    List<String> getAmigos(String token) throws RemoteException, ExcepcionChat;

    // elimina la amistad en los dos sentidos porque la amistad es biyectiva
    void eliminarAmigo(String token, String amigo) throws RemoteException, ExcepcionChat;

    // ---- grupos de amistad con nombre (privados del propietario; NO crean/sustituyen amistad) ----

    // crea un grupo nombrado propio; falla si nombre invalido o ya existe para el propietario. Devuelve id
    long crearGrupo(String token, String nombre) throws RemoteException, ExcepcionChat;

    // elimina un grupo propio (y sus miembros); no afecta a la amistad
    void eliminarGrupo(String token, long grupo) throws RemoteException, ExcepcionChat;

    // grupos propios con sus miembros
    java.util.List<Grupo> getGrupos(String token) throws RemoteException, ExcepcionChat;

    // miembros de un grupo propio
    java.util.List<String> getMiembrosGrupo(String token, long grupo) throws RemoteException, ExcepcionChat;

    // anade un usuario registrado al grupo propio; NO crea amistad; exige que el usuario exista
    void anadirMiembroGrupo(String token, long grupo, String usuario) throws RemoteException, ExcepcionChat;

    // quita un miembro del grupo propio; no afecta a la amistad
    void quitarMiembroGrupo(String token, long grupo, String usuario) throws RemoteException, ExcepcionChat;
}
