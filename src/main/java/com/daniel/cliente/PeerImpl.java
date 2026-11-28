package com.daniel.cliente;

import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.IPeer;
import com.daniel.compartido.Mensaje;

import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

/**
 * Objeto RMI <b>del cliente</b> que recibe mensajes <b>P2P directamente de otros clientes</b>.
 *
 * <p>Esta interfaz ({@link IPeer}) es la UNICA via por la que viajan los mensajes de chat:
 * <b>nunca pasan por el servidor</b>. No expone nada sensible. Cada mensaje se valida:</p>
 * <ul>
 *   <li>{@link Mensaje#esValido()} (remitente no vacio, texto no vacio, longitud maxima);</li>
 *   <li>remitente != yo;</li>
 *   <li>remitente es un <b>amigo conectado</b>;</li>
 *   <li>la <b>claveCanal</b> coincide con la que dio el servidor a esa pareja (comparacion constante).</li>
 * </ul>
 * Si algo falla se <b>descarta</b> y se lanza {@link ExcepcionChat}; nadie puede hacerse pasar por otro.
 */
public class PeerImpl extends UnicastRemoteObject implements IPeer {

    private final Cliente cliente;

    public PeerImpl(Cliente cliente) throws RemoteException {
        super();
        this.cliente = cliente;
    }

    /** @param puerto puerto TCP en el que se exporta este peer (0 = anonimo; fijo mejor para firewalls) */
    public PeerImpl(Cliente cliente, int puerto) throws RemoteException {
        super(puerto);
        this.cliente = cliente;
    }

    @Override
    public void recibirMensaje(Mensaje mensaje, String claveCanal) throws RemoteException, ExcepcionChat {
        // 1) formato
        if (mensaje == null || !mensaje.esValido()) {
            throw new ExcepcionChat("Mensaje invalido");
        }
        String remitente = mensaje.getRemitente();

        // 2) no me puedo mandar mensajes a mi mismo
        if (remitente.equalsIgnoreCase(cliente.getUsuario())) {
            throw new ExcepcionChat("Remitente no valido");
        }

        GestorConversacion gestor = cliente.getGestor();
        if (gestor == null) {
            throw new ExcepcionChat("No hay sesion activa");
        }

        // 3) remitente es un amigo conectado
        if (!gestor.esAmigoConectado(remitente)) {
            throw new ExcepcionChat("Remitente no es un amigo conectado");
        }

        // 4) claveCanal correcta para esa pareja
        if (!gestor.claveCanalCoincide(remitente, claveCanal)) {
            throw new ExcepcionChat("Clave de canal incorrecta");
        }

        // ok: registrar + notificar a la GUI (sin pasar por el servidor)
        gestor.recibir(mensaje);
        cliente.notificarMensajeRecibido(mensaje);
    }
}
