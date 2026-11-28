package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.Arrays;

/**
 * <b>Persona A.</b> Cambio de contraseña (escenario b + extra).
 *
 * <p>Pide la clave actual para confirmar + la nueva (+ confirmacion) y llama
 * {@code cliente.cambiarClave(actual, nueva)} (RMI FUERA del EDT). Ambos {@code char[]}
 * se limpian. Cubre "la clave de acceso podra ser modificada por el cliente".</p>
 */
public class DialogoCambiarClave extends JDialog {

    private final Cliente cliente;

    private final JPasswordField campoActual = new JPasswordField(16);
    private final JPasswordField campoNueva = new JPasswordField(16);
    private final JPasswordField campoNueva2 = new JPasswordField(16);
    private final JLabel estado = new JLabel(" ");
    private final JButton botonAceptar = new JButton("Cambiar clave");

    public DialogoCambiarClave(JFrame padre, Cliente cliente) {
        super(padre, "Cambiar clave", true);
        this.cliente = cliente;
        construir();
    }

    private void construir() {
        setSize(360, 220);
        setLocationRelativeTo(getParent());

        JPanel formulario = new JPanel(new GridLayout(3, 2, 4, 4));
        formulario.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        formulario.add(new JLabel("Clave actual:"));
        formulario.add(campoActual);
        formulario.add(new JLabel("Clave nueva:"));
        formulario.add(campoNueva);
        formulario.add(new JLabel("Repetir nueva:"));
        formulario.add(campoNueva2);

        JPanel sur = new JPanel(new BorderLayout());
        sur.add(botonAceptar, BorderLayout.NORTH);
        sur.add(estado, BorderLayout.SOUTH);

        add(formulario, BorderLayout.CENTER);
        add(sur, BorderLayout.SOUTH);

        botonAceptar.addActionListener(e -> cambiar());
        setVisible(true);
    }

    private void cambiar() {
        char[] actual = campoActual.getPassword();
        char[] nueva = campoNueva.getPassword();
        char[] nueva2 = campoNueva2.getPassword();
        try {
            if (actual.length == 0 || nueva.length == 0) {
                estado.setText("Rellena todos los campos.");
                return;
            }
            if (!Arrays.equals(nueva, nueva2)) {
                estado.setText("La nueva clave no coincide.");
                return;
            }
            botonAceptar.setEnabled(false);
            estado.setText("Cambiando...");

            final char[] actualC = Arrays.copyOf(actual, actual.length);
            final char[] nuevaC = Arrays.copyOf(nueva, nueva.length);
            Thread hilo = new Thread(() -> {
                try {
                    cliente.cambiarClave(actualC, nuevaC); // limpia ambos en finally
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this, "Clave cambiada.",
                                "Cambiar clave", JOptionPane.INFORMATION_MESSAGE);
                        dispose();
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        estado.setText("No se pudo cambiar la clave.");
                        botonAceptar.setEnabled(true);
                        JOptionPane.showMessageDialog(this, mensaje(ex), "Cambiar clave", JOptionPane.ERROR_MESSAGE);
                    });
                }
            }, "cambiar-clave");
            hilo.setDaemon(true);
            hilo.start();
        } finally {
            Cliente.borrar(actual);
            Cliente.borrar(nueva);
            Cliente.borrar(nueva2);
            campoActual.setText("");
            campoNueva.setText("");
            campoNueva2.setText("");
        }
    }

    private static String mensaje(Exception ex) {
        String m = ex.getMessage();
        return (m == null || m.isBlank()) ? ex.toString() : m;
    }
}
