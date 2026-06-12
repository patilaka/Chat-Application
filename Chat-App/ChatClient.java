// Model: Claude Fable 5

import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import org.json.*;

public class ChatClient extends Frame implements ActionListener, Runnable {
    private Socket socket;
    private PrintWriter out;
    private BufferedReader in;
    private final String serverAddress;
    private String username;

    // UI components
    private TextField loginField;       // for username input
    private Button loginButton;
    private Panel loginPanel;

    private TextArea chatArea;
    private TextField inputField;
    private Button sendButton;
    private Button disconnectButton;
    private java.awt.List userList;     // displays online users

    private volatile boolean connected = false;

    public ChatClient(String serverAddress) {
        this.serverAddress = serverAddress;
        setupUI();
        // Start the login panel first; connection is established after login
    }

    private void setupUI() {
        setTitle("Java Chat Client");
        setSize(600, 450);
        setLayout(new BorderLayout());

        // --- Login Panel ---
        loginPanel = new Panel(new FlowLayout());
        loginPanel.add(new Label("Nickname:"));
        loginField = new TextField(15);
        loginPanel.add(loginField);
        loginButton = new Button("Connect");
        loginPanel.add(loginButton);
        add(loginPanel, BorderLayout.NORTH);

        // --- Chat Area (center) ---
        chatArea = new TextArea();
        chatArea.setEditable(false);
        add(chatArea, BorderLayout.CENTER);

        // --- Right panel for user list ---
        Panel rightPanel = new Panel(new BorderLayout());
        rightPanel.add(new Label("Online Users"), BorderLayout.NORTH);
        userList = new java.awt.List();
        rightPanel.add(userList, BorderLayout.CENTER);
        add(rightPanel, BorderLayout.EAST);

        // --- Bottom input panel ---
        Panel bottomPanel = new Panel(new BorderLayout());
        inputField = new TextField();
        sendButton = new Button("Send");
        disconnectButton = new Button("Leave");
        Panel buttonPanel = new Panel(new GridLayout(1, 2));
        buttonPanel.add(sendButton);
        buttonPanel.add(disconnectButton);
        bottomPanel.add(inputField, BorderLayout.CENTER);
        bottomPanel.add(buttonPanel, BorderLayout.EAST);
        add(bottomPanel, BorderLayout.SOUTH);

        // Initially disable chat controls until logged in
        setChatEnabled(false);

        // Event listeners
        loginButton.addActionListener(e -> doLogin());
        loginField.addActionListener(e -> doLogin());
        sendButton.addActionListener(this);
        inputField.addActionListener(this);
        disconnectButton.addActionListener(e -> disconnect());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                disconnect();
                System.exit(0);
            }
        });

        setVisible(true);
    }

    private void setChatEnabled(boolean enabled) {
        inputField.setEnabled(enabled);
        sendButton.setEnabled(enabled);
        disconnectButton.setEnabled(enabled);
        if (!enabled) {
            inputField.setText("");
        }
    }

    private void doLogin() {
        String name = loginField.getText().trim();
        if (name.isEmpty()) {
            appendToChat("[Error] Please enter a nickname.");
            return;
        }
        // Save username and start the connection thread
        username = name;
        loginPanel.setVisible(false);
        new Thread(this, "Client-Worker-Thread").start();
    }

    // Thread‑safe chat append
    private void appendToChat(String text) {
        EventQueue.invokeLater(() -> chatArea.append(text + "\n"));
    }

    private void updateUserList(java.util.List<String> users) {
        EventQueue.invokeLater(() -> {
            userList.removeAll();
            for (String u : users) {
                userList.add(u);
            }
        });
    }

    private synchronized void sendJson(JSONObject json) {
        if (out != null) {
            out.println(json.toString());
        }
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        String text = inputField.getText().trim();
        if (text.isEmpty() || out == null || !connected) return;
        inputField.setText("");

        // Command detection
        if (text.startsWith("/msg ")) {
            // /msg user message
            String[] parts = text.split(" ", 3);
            if (parts.length >= 3) {
                JSONObject pm = new JSONObject();
                pm.put("type", "private");
                pm.put("to", parts[1]);
                pm.put("content", parts[2]);
                sendJson(pm);
            } else {
                appendToChat("[Error] Usage: /msg <username> <message>");
            }
        } else if (text.equals("/users")) {
            JSONObject req = new JSONObject();
            req.put("type", "users");
            sendJson(req);
        } else {
            // Normal public message
            JSONObject msg = new JSONObject();
            msg.put("type", "message");
            msg.put("content", text);
            sendJson(msg);
            // The server will echo it back to us (and others) – we'll display it there
        }
    }

    @Override
    public void run() {
        try {
            appendToChat("⏳ Connecting to " + serverAddress + ":" + 5000 + "...");
            socket = new Socket(serverAddress, 5000);
            out = new PrintWriter(socket.getOutputStream(), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            // Send join request
            JSONObject join = new JSONObject();
            join.put("type", "join");
            join.put("username", username);
            out.println(join.toString());

            // Read server messages
            String line;
            while ((line = in.readLine()) != null) {
                try {
                    JSONObject msg = new JSONObject(line);
                    String type = msg.optString("type");
                    switch (type) {
                        case "system" -> appendToChat("[System] " + msg.optString("content"));
                        case "error" -> appendToChat("[Error] " + msg.optString("content"));
                        case "message" -> {
                            String from = msg.optString("from", "Unknown");
                            String content = msg.optString("content", "");
                            if (from.equals(username)) {
                                appendToChat("[You]: " + content);
                            } else {
                                appendToChat("[" + from + "]: " + content);
                            }
                        }
                        case "private" -> {
                            String from = msg.optString("from", "Unknown");
                            String content = msg.optString("content", "");
                            appendToChat("[Private from " + from + "]: " + content);
                        }
                        case "private_sent" -> {
                            String to = msg.optString("to", "Unknown");
                            String content = msg.optString("content", "");
                            appendToChat("[You -> " + to + "]: " + content);
                        }
                        case "userlist" -> {
                            JSONArray arr = msg.optJSONArray("users");
                            if (arr != null) {
                                java.util.List<String> userListData = new ArrayList<>();
                                for (int i = 0; i < arr.length(); i++) {
                                    userListData.add(arr.getString(i));
                                }
                                updateUserList(userListData);
                            }
                        }
                        default -> appendToChat("[Unknown]: " + line);
                    }
                } catch (JSONException e) {
                    appendToChat("[Raw]: " + line);
                }
            }
        } catch (IOException e) {
            appendToChat("[Error] Connection lost: " + e.getMessage());
        } finally {
            connected = false;
            EventQueue.invokeLater(() -> setChatEnabled(false));
            disconnect();
        }
        connected = true;
        EventQueue.invokeLater(() -> setChatEnabled(true));
    }

    private synchronized void disconnect() {
        if (socket != null && !socket.isClosed()) {
            try {
                // Send a leave message before closing (optional)
                if (out != null) {
                    JSONObject bye = new JSONObject();
                    bye.put("type", "leave");
                    out.println(bye.toString());
                }
                out.close();
                in.close();
                socket.close();
            } catch (IOException ignored) {}
        }
        appendToChat("🔌 Disconnected from server.");
    }

    public static void main(String[] args) {
        // You can change "localhost" to the server IP
        new ChatClient("localhost");
    }
}
