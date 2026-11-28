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

/**
 * <b>Persona A.</b> Enviar y aceptar/rechazar amistad.
 *
 * <p>Usa {@code cliente.solicitarAmistad(...)}, {@code cliente.getSolicitudesPendientes()},
 * {@code cliente.responderSolicitud(origen, aceptar)} (RMI FUERA del EDT). La amistad no
 * se considera completa hasta que el otro <b>confirma</b>; las solicitudes pendientes se
 * piden al conectar. Cubre escenario (c) / opcional. Lo embebe la Persona B en
 * {@code VentanaPrincipal}.</p>
 */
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

        // enviar solicitud por nombre conocido
        JPanel envio = new JPanel();
        envio.setLayout(new BoxLayout(envio, BoxLayout.X_AXIS));
        envio.setBorder(new EmptyBorder(2, 2, 2, 2));
        envio.add(new JLabel("Usuario:"));
        envio.add(campoDestino);
        envio.add(botonEnviar);
        botonEnviar.addActionListener(e -> solicitar());

        // pendientes recibidas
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

    /** recarga las solicitudes pendientes FUERA del EDT */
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
            } catch (Exception ignored) {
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
        final String d = destino;
        Thread hilo = new Thread(() -> {
            try {
                cliente.solicitarAmistad(d);
                SwingUtilities.invokeLater(() -> {
                    estado.setText("Solicitud enviada a " + d + ".");
                    campoDestino.setText("");
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> {
                    estado.setText("No se pudo enviar.");
                    JOptionPane.showMessageDialog(this, mensaje(ex), "Solicitar amistad", JOptionPane.ERROR_MESSAGE);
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
                    JOptionPane.showMessageDialog(this, mensaje(ex), "Solicitudes", JOptionPane.ERROR_MESSAGE);
                });
            }
        }, "responder-solicitud");
        hilo.setDaemon(true);
        hilo.start();
    }

    private static String mensaje(Exception ex) {
        String m = ex.getMessage();
        return (m == null || m.isBlank()) ? ex.toString() : m;
    }
}
