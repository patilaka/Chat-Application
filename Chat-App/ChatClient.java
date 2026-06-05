import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;

public class ChatClient extends Frame implements ActionListener, Runnable {
    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    private final String serverAddress;

    private TextField inputField;
    private TextArea chatArea;
    private Button sendButton;

    public ChatClient(String serverAddress) {
        this.serverAddress = serverAddress;
        setupUI();
        
        new Thread(this, "Client-Worker-Thread").start();
    }

    private void setupUI() {
        setTitle("Java Chat Client");
        setSize(500, 400);
        setLayout(new BorderLayout());

        chatArea = new TextArea();
        chatArea.setEditable(false);

        inputField = new TextField();
        sendButton = new Button("Send");

        Panel bottomPanel = new Panel(new BorderLayout());
        bottomPanel.add(inputField, BorderLayout.CENTER);
        bottomPanel.add(sendButton, BorderLayout.EAST);

        add(chatArea, BorderLayout.CENTER);
        add(bottomPanel, BorderLayout.SOUTH);

        inputField.addActionListener(this);
        sendButton.addActionListener(this);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                disconnect();
                System.exit(0);
            }
        });

        setVisible(true);
    }

    private void showError(String message) {
        chatArea.append("[Error] " + message + "\n");
    }

    private synchronized void disconnect() {
        try {
            if (out != null) out.close();
            if (in != null) in.close();
            if (socket != null && !socket.isClosed()) socket.close();
        } catch (IOException e) {
            showError("Error closing connection: " + e.getMessage());
        }
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        String message = inputField.getText().trim();
        if (!message.isEmpty() && out != null) {
            out.println(message);
            
            chatArea.append("[You]: " + message + "\n");
            inputField.setText("");
        }
    }

    @Override
    public void run() {
        try {
            chatArea.append("⏳ Connecting to server at " + serverAddress + "...\n");
            socket = new Socket(serverAddress, 5000);
            out = new PrintWriter(socket.getOutputStream(), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            chatArea.append("✅ Connected successfully!\n");

            String incomingMessage;
            while ((incomingMessage = in.readLine()) != null) {
                chatArea.append(incomingMessage + "\n");
            }
        } catch (IOException e) {
            showError("Disconnected from server: " + e.getMessage());
        } finally {
            disconnect();
        }
    }

    public static void main(String[] args) {
        new ChatClient("localhost");
    }
}