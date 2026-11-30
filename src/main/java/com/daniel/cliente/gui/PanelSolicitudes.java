package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;

// panel de amistades (apartado c), va dentro de la ventana principal
// arriba se envia una solicitud a un usuario por su nombre y abajo se aceptan o rechazan las pendientes
// la amistad no existe hasta que el otro la acepta, y las solicitudes se guardan aunque el otro no este conectado
public class PanelSolicitudes extends JPanel {

    private final Cliente cliente;

    private final JTextField campoDestino = new JTextField(12);
    private final JButton botonEnviar = new JButton("Solicitar");
    private final DefaultListModel<String> modeloPendientes = new DefaultListModel<>();
    private final JList<String> listaPendientes = new JList<>(modeloPendientes);
    private final JButton botonAceptar = new JButton("Aceptar");
    private final JButton botonRechazar = new JButton("Rechazar");
    private final JLabel estado = new JLabel(" ");

    public PanelSolicitudes(Cliente cliente) {
        this.cliente = cliente;
        construir();
    }

    private void construir() {
        setLayout(new BorderLayout(4, 4));
        setBorder(BorderFactory.createTitledBorder("Amistad"));

        // enviar solicitud a un nombre conocido
        JPanel envio = new JPanel();
        envio.setLayout(new BoxLayout(envio, BoxLayout.X_AXIS));
        envio.setBorder(new EmptyBorder(2, 2, 2, 2));
        envio.add(new JLabel("Usuario:"));
        envio.add(campoDestino);
        envio.add(botonEnviar);
        botonEnviar.addActionListener(e -> solicitar());

        // solicitudes recibidas pendientes de responder
        listaPendientes.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane scroll = new JScrollPane(listaPendientes);
        scroll.setPreferredSize(new Dimension(180, 100));
        JPanel pendientes = new JPanel(new BorderLayout(4, 4));
        pendientes.add(new JLabel("Solicitudes pendientes:"), BorderLayout.NORTH);
        pendientes.add(scroll, BorderLayout.CENTER);
        JPanel acciones = new JPanel();
        acciones.add(botonAceptar);
        acciones.add(botonRechazar);
        pendientes.add(acciones, BorderLayout.SOUTH);
        botonAceptar.addActionListener(e -> responder(true));
        botonRechazar.addActionListener(e -> responder(false));

        add(envio, BorderLayout.NORTH);
        add(pendientes, BorderLayout.CENTER);
        add(estado, BorderLayout.SOUTH);

        refrescar();
    }

    // vuelve a pedir las pendientes al servidor, se llama al conectarse y cuando llega el callback nuevaSolicitud
    public void refrescar() {
        if (!cliente.haySesion()) {
            return;
        }
        Thread hilo = new Thread(() -> {
            try {
                List<String> pendientes = cliente.getSolicitudesPendientes();
                SwingUtilities.invokeLater(() -> {
                    modeloPendientes.clear();
                    for (String p : pendientes) {
                        modeloPendientes.addElement(p);
                    }
                });
            } catch (Exception ex) {
                // no sacamos ventana porque se llama sola, pero avisamos en el panel
                SwingUtilities.invokeLater(() ->
                        estado.setText("No se pudieron cargar las solicitudes: " + VentanaLogin.mensajeError(ex)));
            }
        }, "solicitudes-pendientes");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void solicitar() {
        String destino = campoDestino.getText().trim();
        if (destino.isEmpty()) {
            estado.setText("Indica un usuario.");
            return;
        }
        // el servidor comprueba que exista, que no sea uno mismo y que no seais ya amigos
        Thread hilo = new Thread(() -> {
            try {
                cliente.solicitarAmistad(destino);
                SwingUtilities.invokeLater(() -> {
                    estado.setText("Solicitud enviada a " + destino + ".");
                    campoDestino.setText("");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    estado.setText("No se pudo enviar.");
                    JOptionPane.showMessageDialog(this, VentanaLogin.mensajeError(ex), "Solicitar amistad",
                            JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "solicitar-amistad");
        hilo.setDaemon(true);
        hilo.start();
    }

    private void responder(boolean aceptar) {
        String origen = listaPendientes.getSelectedValue();
        if (origen == null) {
            estado.setText("Selecciona una solicitud.");
            return;
        }
        Thread hilo = new Thread(() -> {
            try {
                cliente.responderSolicitud(origen, aceptar);
                SwingUtilities.invokeLater(() -> {
                    estado.setText(aceptar ? "Amigo aceptado: " + origen : "Solicitud rechazada: " + origen);
                    refrescar();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    estado.setText("No se pudo responder.");
                    JOptionPane.showMessageDialog(this, VentanaLogin.mensajeError(ex), "Solicitudes",
                            JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "responder-solicitud");
        hilo.setDaemon(true);
        hilo.start();
    }
}
