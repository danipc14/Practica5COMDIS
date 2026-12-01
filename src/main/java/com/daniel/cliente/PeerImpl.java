package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

/**
 * Objeto RMI del cliente que recibe mensajes P2P directamente de otros clientes.
 *
 * Esta interfaz IPEER es la UNICA via por la que viajan los mensajes de chat:
 * nunca pasan por el servidor. Cada mensaje se valida.
 * Si algo falla se descarta y se lanza ExcepcionChat; nadie puede hacerse pasar por otro.
 */
public class PeerImpl extends UnicastRemoteObject implements IPeer {

    private final Cliente cliente;

    /** @param puerto puerto TCP en el que se exporta este peer */
    public PeerImpl(Cliente cliente, int puerto) throws RemoteException {
        super(puerto);
        this.cliente = cliente;
    }

    @Override
    public void recibirMensaje(Mensaje mensaje, String claveCanal) throws RemoteException, ExcepcionChat {
        // formato
        if (mensaje == null || !mensaje.esValido()) {
            throw new ExcepcionChat("Mensaje invalido");
        }
        String remitente = mensaje.getRemitente();

        // no me puedo mandar mensajes a mi mismo
        if (remitente.equalsIgnoreCase(cliente.getUsuario())) {
            throw new ExcepcionChat("Remitente no valido");
        }

        GestorConversacion gestor = cliente.getGestor();
        if (gestor == null) {
            throw new ExcepcionChat("No hay sesion activa");
        }

        // remitente es un amigo conectado
        if (!gestor.esAmigoConectado(remitente)) {
            throw new ExcepcionChat("Remitente no es un amigo conectado");
        }

        // claveCanal correcta para esa pareja
        if (!gestor.claveCanalCoincide(remitente, claveCanal)) {
            throw new ExcepcionChat("Clave de canal incorrecta");
        }

        // ok: registrar + notificar a la GUI (sin pasar por el servidor)
        gestor.recibir(mensaje);
        cliente.notificarMensajeRecibido(mensaje);
    }
}
