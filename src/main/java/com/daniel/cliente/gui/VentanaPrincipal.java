package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;
import com.daniel.cliente.Conversacion;
import com.daniel.cliente.GestorConversacion;
import com.daniel.compartido.Mensaje;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>Persona B.</b> Ventana principal: lista de amigos + presencia + panel de chat.
 *
 * <p>Se refresca por los callbacks RMI ({@code amigoConectado}/{@code amigoDesconectado}/
 * {@code nuevoAmigo}/{@code amistadEliminada}) que {@code ClienteImpl} reenvia ya en el EDT.
 * Las llamadas remotas ({@code getAmigos}, solicitudes...) se hacen FUERA del EDT.
 * Embebe {@link PanelChat} (B); deja hueco a {@code PanelSolicitudes} (tu compañero, Persona A).
 * Al cerrar hace logout + unexport via {@code Cliente.cerrar()}.</p>
 */
public class VentanaPrincipal extends JFrame {

    private final Cliente cliente;

    private final DefaultListModel<String> modeloAmigos = new DefaultListModel<>();
    private final JList<String> listaAmigos = new JList<>(modeloAmigos);
    private final PanelChat panelChat;
    private final JLabel estado;
    private PanelSolicitudes panelSolicitudes;
    private PanelGrupos panelGrupos;

    public VentanaPrincipal(Cliente cliente) {
        super("Chat - " + (cliente.getUsuario() == null ? "" : cliente.getUsuario()));
        this.cliente = cliente;
        this.panelChat = new PanelChat(cliente.getUsuario() == null ? "" : cliente.getUsuario());
        this.estado = new JLabel("Conectado.");

        construir();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cliente.cerrar(); // logout + unexport
            }
        });

        refrescarAmigos();
        pedirPendientes(); // solicitudes de amistad pendientes al conectar
    }

    private void construir() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(800, 500);
        setLocationRelativeTo(null);

        // menu: cambiar clave (dialogo de la Persona A) + salir
        JMenuBar barra = new JMenuBar();
        JMenu menu = new JMenu("Cuenta");
        JMenuItem cambiarClave = new JMenuItem("Cambiar clave...");
        cambiarClave.addActionListener(e -> {
            // dialogo de la Persona A; constructor muestra el dialogo
            new DialogoCambiarClave(this, cliente);
        });
        JMenuItem salir = new JMenuItem("Salir");
        salir.addActionListener(e -> {
            dispose();
            cliente.cerrar();
        });
        menu.add(cambiarClave);
        menu.addSeparator();
        menu.add(salir);
        barra.add(menu);
        setJMenuBar(barra);

        // lista de amigos (izquierda); el modelo guarda NOMBRES CRUDOS, la presencia la pinta el renderer
        listaAmigos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaAmigos.setBorder(BorderFactory.createTitledBorder("Amigos"));
        listaAmigos.setCellRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                   boolean isSelected, boolean cellHasFocus) {
                java.awt.Component comp =
                        super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (comp instanceof JLabel lbl && value instanceof String nombre) {
                    GestorConversacion g = cliente.getGestor();
                    boolean online = g != null && g.esAmigoConectado(nombre);
                    lbl.setText(nombre + (online ? "   (en linea)" : ""));
                }
                return comp;
            }
        });
        listaAmigos.addListSelectionListener(ev -> {
            if (ev.getValueIsAdjusting()) {
                return;
            }
            String amigo = listaAmigos.getSelectedValue();
            if (amigo == null) {
                return;
            }
            GestorConversacion g = cliente.getGestor();
            if (g != null) {
                Conversacion c = g.getOrCreate(amigo);
                panelChat.setConversacion(c);
            }
        });
        JScrollPane scrollAmigos = new JScrollPane(listaAmigos);
        scrollAmigos.setPreferredSize(new Dimension(200, 0));

        // solicitudes de amistad (Persona A) + grupos de amistad con nombre, embebido abajo de la lista
        panelSolicitudes = new PanelSolicitudes(cliente);
        panelGrupos = new PanelGrupos(cliente);
        JPanel surAmigos = new JPanel(new java.awt.GridLayout(2, 1));
        surAmigos.add(panelSolicitudes);
        surAmigos.add(panelGrupos);
        JPanel panelAmigos = new JPanel(new BorderLayout());
        panelAmigos.add(scrollAmigos, BorderLayout.CENTER);
        panelAmigos.add(surAmigos, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, panelAmigos, panelChat);
        split.setDividerLocation(220);

        add(split, BorderLayout.CENTER);
        add(estado, BorderLayout.SOUTH);
    }

    /** refresca la lista de amigos (con marca de presencia) FUERA del EDT */
    public void refrescarAmigos() {
        if (!cliente.haySesion()) {
            return;
        }
        Thread hilo = new Thread(() -> {
            List<String> amigos = new ArrayList<>();
            try {
                amigos.addAll(cliente.getAmigos());
            } catch (Exception e) {
                // si falla, mostramos lo que sepa el gestor
            }
            SwingUtilities.invokeLater(() -> {
                String seleccionado = listaAmigos.getSelectedValue();
                modeloAmigos.clear();
                for (String a : amigos) {
                    modeloAmigos.addElement(a);
                }
                if (seleccionado != null) {
                    listaAmigos.setSelectedValue(seleccionado, true);
                }
                listaAmigos.repaint(); // repintar presencia
                Conversacion c = panelChat.getConversacion();
                if (c != null) {
                    panelChat.refrescar();
                }
            });
        }, "refrescar-amigos");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** mensaje P2P recibido: refrescar lista + panel si es el amigo seleccionado */
    public void mensajeRecibido(Mensaje m) {
        refrescarAmigos();
        Conversacion c = panelChat.getConversacion();
        if (c != null && c.getAmigo().equalsIgnoreCase(m.getRemitente())) {
            panelChat.refrescar();
        }
    }

    /** solicitud de amistad nueva (callback del servidor) */
    public void solicitudNueva(String origen) {
        estado.setText("Nueva solicitud de amistad de " + origen + ".");
        if (panelSolicitudes != null) {
            panelSolicitudes.refrescar();
        }
        refrescarAmigos();
    }

    /** pide al panel de solicitudes que recargue las pendientes */
    private void pedirPendientes() {
        if (panelSolicitudes != null) {
            panelSolicitudes.refrescar();
        }
    }
}
