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

// ventana principal del chat: lista de amigos y solicitudes a la izquierda y la conversacion a la derecha
// se actualiza con los avisos del servidor y las llamadas remotas se hacen fuera del hilo de swing
public class VentanaPrincipal extends JFrame {

    private final Cliente cliente;

    private final DefaultListModel<String> modeloAmigos = new DefaultListModel<>();
    private final JList<String> listaAmigos = new JList<>(modeloAmigos);
    private final PanelChat panelChat;
    private final JLabel estado;
    private PanelSolicitudes panelSolicitudes;

    public VentanaPrincipal(Cliente cliente) {
        super("Chat - " + (cliente.getUsuario() == null ? "" : cliente.getUsuario()));
        this.cliente = cliente;
        this.panelChat = new PanelChat(cliente.getUsuario() == null ? "" : cliente.getUsuario());
        this.estado = new JLabel("Conectado.");

        construir();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cliente.cerrar(); // logout y desexportar los objetos
            }
        });

        refrescarAmigos();
        pedirPendientes(); // solicitudes que llegaron mientras estabamos desconectados
    }

    // monta el menu, la lista de amigos, el panel de solicitudes y el chat
    private void construir() {
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(800, 500);
        setLocationRelativeTo(null);

        // menu cuenta: cambiar clave y salir
        JMenuBar barra = new JMenuBar();
        JMenu menu = new JMenu("Cuenta");
        JMenuItem cambiarClave = new JMenuItem("Cambiar clave...");
        cambiarClave.addActionListener(e -> {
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

        // lista de amigos, guarda solo los nombres y el (en linea) se pinta segun el gestor de conversaciones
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
        // al seleccionar un amigo se muestra su conversacion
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

        // solicitudes de amistad debajo de la lista de amigos, la lista se queda con el resto del alto
        panelSolicitudes = new PanelSolicitudes(cliente);

        // boton para borrar al amigo seleccionado (la lista de amigos puede crecer o disminuir)
        JButton botonEliminar = new JButton("Eliminar amigo");
        botonEliminar.addActionListener(e -> eliminarAmigo());
        JPanel listaYBoton = new JPanel(new BorderLayout());
        listaYBoton.add(scrollAmigos, BorderLayout.CENTER);
        listaYBoton.add(botonEliminar, BorderLayout.SOUTH);

        JPanel panelAmigos = new JPanel(new BorderLayout());
        panelAmigos.add(listaYBoton, BorderLayout.CENTER);
        panelAmigos.add(panelSolicitudes, BorderLayout.SOUTH);

        // columna izquierda algo mas ancha para que se lea bien el campo de usuario al solicitar
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, panelAmigos, panelChat);
        split.setDividerLocation(260);

        add(split, BorderLayout.CENTER);
        add(estado, BorderLayout.SOUTH);
    }

    // pide los amigos al servidor en otro hilo y repinta la lista con quien esta en linea
    public void refrescarAmigos() {
        if (!cliente.haySesion()) {
            return;
        }
        Thread hilo = new Thread(() -> {
            List<String> amigos = new ArrayList<>();
            try {
                amigos.addAll(cliente.getAmigos());
            } catch (Exception e) {
                // si falla dejamos la lista vacia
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
                listaAmigos.repaint(); // para que se actualice el en linea
                Conversacion c = panelChat.getConversacion();
                if (c != null && !amigos.contains(c.getAmigo())) {
                    // ya no es amigo (lo hemos eliminado o nos ha eliminado), cerramos su conversacion
                    panelChat.setConversacion(null);
                } else if (c != null) {
                    panelChat.refrescar();
                }
            });
        }, "refrescar-amigos");
        hilo.setDaemon(true);
        hilo.start();
    }

    // ha llegado un mensaje, refrescamos el chat si es del amigo que tenemos abierto
    public void mensajeRecibido(Mensaje m) {
        refrescarAmigos();
        Conversacion c = panelChat.getConversacion();
        if (c != null && c.getAmigo().equalsIgnoreCase(m.getRemitente())) {
            panelChat.refrescar();
        }
    }

    // ha llegado una solicitud de amistad, avisamos y recargamos las pendientes
    public void solicitudNueva(String origen) {
        estado.setText("Nueva solicitud de amistad de " + origen + ".");
        if (panelSolicitudes != null) {
            panelSolicitudes.refrescar();
        }
        refrescarAmigos();
    }

    // elimina al amigo seleccionado despues de confirmar, el servidor borra la amistad en los dos sentidos
    // y avisa a los dos clientes, que olvidan la clave de canal y dejan de aceptar mensajes del otro
    private void eliminarAmigo() {
        String amigo = listaAmigos.getSelectedValue();
        if (amigo == null) {
            estado.setText("Selecciona un amigo para eliminarlo.");
            return;
        }
        int respuesta = JOptionPane.showConfirmDialog(this,
                "¿Seguro que quieres eliminar a " + amigo + " de tus amigos?",
                "Eliminar amigo", JOptionPane.YES_NO_OPTION);
        if (respuesta != JOptionPane.YES_OPTION) {
            return;
        }
        // llamada rmi fuera del hilo de swing
        Thread hilo = new Thread(() -> {
            try {
                cliente.eliminarAmigo(amigo);
                SwingUtilities.invokeLater(() -> {
                    estado.setText(amigo + " ya no es tu amigo.");
                    refrescarAmigos();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                        VentanaLogin.mensajeError(ex), "Eliminar amigo", JOptionPane.ERROR_MESSAGE));
            }
        }, "eliminar-amigo");
        hilo.setDaemon(true);
        hilo.start();
    }

    // muestra un aviso del servidor (conexiones, desconexiones, amistades) en la barra de abajo
    public void mostrarAviso(String texto) {
        estado.setText(texto);
    }

    // recarga las solicitudes pendientes
    private void pedirPendientes() {
        if (panelSolicitudes != null) {
            panelSolicitudes.refrescar();
        }
    }
}
