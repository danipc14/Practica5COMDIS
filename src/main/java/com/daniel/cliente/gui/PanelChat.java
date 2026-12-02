package com.daniel.cliente.gui;

import com.daniel.cliente.Conversacion;
import com.daniel.compartido.ExcepcionChat;
import com.daniel.compartido.Mensaje;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.rmi.RemoteException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

// panel de chat de la derecha: historial de la conversacion, campo de texto y boton enviar
// el envio va directo al peer del amigo, nunca por el servidor, y se hace en otro hilo para no congelar la ventana
public class PanelChat extends JPanel {

    private static final DateTimeFormatter HORA =
            DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private final String propio;
    private Conversacion conversacion;

    private final JLabel etiquetaConversacion = new JLabel("Selecciona un amigo");
    private final JLabel estado = new JLabel(" ");
    private final JTextArea areaHistorial = new JTextArea();
    private final JTextField campoEntrada = new JTextField();
    private final JButton botonEnviar = new JButton("Enviar");

    public PanelChat(String propio) {
        this.propio = propio;

        setLayout(new BorderLayout(4, 4));
        setBorder(new EmptyBorder(4, 4, 4, 4));

        // cabecera con el nombre del amigo y una linea de estado
        JPanel cabecera = new JPanel(new BorderLayout());
        etiquetaConversacion.setFont(etiquetaConversacion.getFont().deriveFont(Font.BOLD));
        cabecera.add(etiquetaConversacion, BorderLayout.NORTH);
        cabecera.add(estado, BorderLayout.SOUTH);

        // historial de mensajes
        areaHistorial.setEditable(false);
        areaHistorial.setLineWrap(true);
        areaHistorial.setWrapStyleWord(true);
        areaHistorial.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(areaHistorial);
        scroll.setBorder(BorderFactory.createTitledBorder("Conversacion"));

        // campo para escribir y boton enviar
        JPanel entrada = new JPanel();
        entrada.setLayout(new BoxLayout(entrada, BoxLayout.X_AXIS));
        entrada.add(campoEntrada);
        entrada.add(botonEnviar);

        add(cabecera, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(entrada, BorderLayout.SOUTH);

        botonEnviar.addActionListener(this::alPulsarEnviar);
        campoEntrada.addActionListener(this::alPulsarEnviar); // enter tambien envia
        actualizarBoton();
    }

    // cambia la conversacion que se muestra (null para ninguna)
    public void setConversacion(Conversacion conversacion) {
        this.conversacion = conversacion;
        SwingUtilities.invokeLater(() -> {
            etiquetaConversacion.setText(conversacion == null ? "Selecciona un amigo"
                    : "Conversacion con " + conversacion.getAmigo());
            estado.setText(" ");
            actualizarBoton();
        });
        refrescar();
    }

    public Conversacion getConversacion() {
        return conversacion;
    }

    // vuelve a pintar el historial de la conversacion, se puede llamar desde cualquier hilo
    public void refrescar() {
        Conversacion c = conversacion;
        SwingUtilities.invokeLater(() -> {
            if (c == null) {
                areaHistorial.setText("");
                actualizarBoton();
                return;
            }
            StringBuilder sb = new StringBuilder();
            List<Mensaje> historial = c.getHistorial();
            for (Mensaje m : historial) {
                sb.append('[').append(HORA.format(Instant.ofEpochMilli(m.getFecha()))).append("] ")
                        .append(nombre(m.getRemitente())).append(": ")
                        .append(m.getTexto()).append('\n');
            }
            areaHistorial.setText(sb.toString());
            areaHistorial.setCaretPosition(areaHistorial.getDocument().getLength());
            actualizarBoton();
        });
    }

    // nuestros mensajes salen como "yo"
    private String nombre(String remitente) {
        return remitente.equalsIgnoreCase(propio) ? "yo" : remitente;
    }

    // comprueba el texto y lo envia al amigo seleccionado
    private void alPulsarEnviar(ActionEvent e) {
        Conversacion c = conversacion;
        if (c == null) {
            return;
        }
        String texto = campoEntrada.getText().trim();
        if (texto.isEmpty()) {
            return;
        }
        if (texto.length() > Mensaje.LONGITUD_MAXIMA) {
            estado.setText("Demasiado largo (maximo " + Mensaje.LONGITUD_MAXIMA + ").");
            return;
        }
        if (!c.estaConectado()) {
            estado.setText(c.getAmigo() + " no esta conectado.");
            return;
        }
        campoEntrada.setText("");
        estado.setText("Enviando...");
        final String aEnviar = texto;

        // la llamada rmi p2p va en otro hilo para no congelar la ventana
        Thread hilo = new Thread(() -> {
            try {
                c.enviar(aEnviar); // llama a recibirMensaje del peer del amigo, sin pasar por el servidor
                SwingUtilities.invokeLater(() -> {
                    estado.setText(" ");
                    refrescar();
                });
            } catch (RemoteException ex) {
                SwingUtilities.invokeLater(() -> estado.setText("No se pudo enviar (red): " + ex.getMessage()));
            } catch (ExcepcionChat ex) {
                SwingUtilities.invokeLater(() -> estado.setText("No se pudo enviar: " + ex.getMessage()));
            }
        }, "envio-p2p");
        hilo.setDaemon(true);
        hilo.start();
    }

    // solo se puede escribir si el amigo esta conectado
    private void actualizarBoton() {
        Conversacion c = conversacion;
        botonEnviar.setEnabled(c != null && c.estaConectado());
        campoEntrada.setEnabled(c != null && c.estaConectado());
    }
}
