package com.daniel.cliente.gui;

import com.daniel.cliente.Cliente;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.util.Arrays;

// dialogo para dar de alta un usuario nuevo con nombre y clave
// no inicia sesion, al terminar se vuelve a la ventana de login
public class VentanaRegistro extends JDialog {

    private final Cliente cliente;

    private final JTextField campoUsuario = new JTextField(16);
    private final JPasswordField campoClave = new JPasswordField(16);
    private final JPasswordField campoClave2 = new JPasswordField(16);
    private final JLabel estado = new JLabel(" ");
    private final JButton botonRegistrar = new JButton("Dar de alta");

    // modal: mientras esta abierto no se puede usar la ventana de login
    public VentanaRegistro(Cliente cliente, Frame padre) {
        super(padre, "Registro de usuario", true);
        this.cliente = cliente;
        construir();
    }

    private void construir() {
        setSize(360, 220);
        setLocationRelativeTo(getParent());

        JPanel formulario = new JPanel(new GridLayout(3, 2, 4, 4));
        formulario.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        formulario.add(new JLabel("Usuario:"));
        formulario.add(campoUsuario);
        formulario.add(new JLabel("Clave:"));
        formulario.add(campoClave);
        formulario.add(new JLabel("Repetir clave:"));
        formulario.add(campoClave2);

        JPanel sur = new JPanel(new BorderLayout());
        sur.add(botonRegistrar, BorderLayout.NORTH);
        sur.add(estado, BorderLayout.SOUTH);

        add(formulario, BorderLayout.CENTER);
        add(sur, BorderLayout.SOUTH);

        botonRegistrar.addActionListener(e -> registrar());
        setVisible(true);
    }

    private void registrar() {
        String usuario = campoUsuario.getText().trim();
        char[] clave = campoClave.getPassword();
        char[] clave2 = campoClave2.getPassword();
        try {
            // comprobaciones basicas aqui, las de formato (longitud, caracteres) las hace el servidor
            if (usuario.isEmpty() || clave.length == 0) {
                estado.setText("Usuario y clave obligatorios.");
                return;
            }
            if (!Arrays.equals(clave, clave2)) {
                estado.setText("Las claves no coinciden.");
                return;
            }
            botonRegistrar.setEnabled(false);
            estado.setText("Registrando...");

            // copia para el hilo, porque las originales se borran en el finally
            final char[] claveCopia = Arrays.copyOf(clave, clave.length);
            Thread hilo = new Thread(() -> {
                try {
                    cliente.registrar(usuario, claveCopia); // borra la copia al terminar
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(this, "Usuario creado. Inicia sesion.",
                                "Registro", JOptionPane.INFORMATION_MESSAGE);
                        dispose();
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        estado.setText("No se pudo registrar.");
                        botonRegistrar.setEnabled(true);
                        JOptionPane.showMessageDialog(this, VentanaLogin.mensajeError(ex), "Registro",
                                JOptionPane.ERROR_MESSAGE);
                    });
                }
            }, "registro");
            hilo.setDaemon(true);
            hilo.start();
        } finally {
            // borramos las claves de memoria y de los campos pase lo que pase
            Cliente.borrar(clave);
            Cliente.borrar(clave2);
            campoClave.setText("");
            campoClave2.setText("");
        }
    }
}
