// Model:Claude Fable 5

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class ChatServer {
    // User registry: username -> ClientHandler
    private static final Map<String, ClientHandler> users = new ConcurrentHashMap<>();
    private static final ExecutorService threadPool = Executors.newCachedThreadPool();
    private static final int PORT = 5000;

    public static void main(String[] args) {
        System.out.println("🚀 Server starting on port " + PORT + "...");
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("✅ Server ready. Waiting for connections...");
            while (true) {
                Socket clientSocket = serverSocket.accept();
                threadPool.execute(new ClientHandler(clientSocket));
            }
        } catch (IOException e) {
            System.err.println("❌ Server crashed: " + e.getMessage());
        } finally {
            threadPool.shutdown();
        }
    }

    // --- Broadcasting ---
    static void broadcast(JSONObject message, ClientHandler exclude) {
        String msgStr = message.toString();
        for (ClientHandler client : users.values()) {
            if (client != exclude) {
                client.sendMessage(msgStr);
            }
        }
    }

    // Broadcast to all except the sender (for join/leave announcements)
    static void broadcastSystem(String text, ClientHandler exclude) {
        JSONObject msg = new JSONObject();
        msg.put("type", "system");
        msg.put("content", text);
        broadcast(msg, exclude);
    }

    // --- User management ---
    static boolean addUser(String name, ClientHandler handler) {
        return users.putIfAbsent(name, handler) == null;
    }

    static void removeUser(String name) {
        users.remove(name);
    }

    static ClientHandler getUser(String name) {
        return users.get(name);
    }

    static Set<String> getUserNames() {
        return new HashSet<>(users.keySet());
    }

    // --- Client Handler ---
    static class ClientHandler implements Runnable {
        private final Socket socket;
        private BufferedReader in;
        private PrintWriter out;
        private String username;

        public ClientHandler(Socket socket) {
            this.socket = socket;
            try {
                this.out = new PrintWriter(socket.getOutputStream(), true);
                this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            } catch (IOException e) {
                System.err.println("❌ Error setting up client streams: " + e.getMessage());
            }
        }

        @Override
        public void run() {
            if (in == null || out == null) {
                cleanup();
                return;
            }
            try {
                // Wait for the first message – must be a "join" command
                String line = in.readLine();
                if (line == null) return;
                JSONObject joinMsg = new JSONObject(line);
                if (!"join".equals(joinMsg.optString("type"))) {
                    sendError("First message must be a join request.");
                    return;
                }
                String name = joinMsg.optString("username", "").trim();
                if (name.isEmpty() || name.length() > 20) {
                    sendError("Username must be 1-20 characters.");
                    return;
                }
                if (!addUser(name, this)) {
                    sendError("Username already taken. Choose another.");
                    return;
                }
                this.username = name;
                // Welcome the new user
                JSONObject welcome = new JSONObject();
                welcome.put("type", "system");
                welcome.put("content", "Welcome, " + username + "! Connected to the chat.");
                sendMessage(welcome.toString());

                // Announce to others
                broadcastSystem(username + " has joined the chat.", this);
                // Send current user list to the new user
                sendUserList();

                // Main loop: process incoming JSON commands
                while ((line = in.readLine()) != null) {
                    JSONObject msg;
                    try {
                        msg = new JSONObject(line);
                    } catch (JSONException e) {
                        sendError("Invalid JSON format.");
                        continue;
                    }
                    String type = msg.optString("type");
                    switch (type) {
                        case "message" -> handlePublicMessage(msg);
                        case "private" -> handlePrivateMessage(msg);
                        case "users" -> sendUserList();
                        case "ping" -> {}  // keep-alive, do nothing
                        default -> sendError("Unknown command: " + type);
                    }
                }
            } catch (IOException e) {
                System.out.println("❗ Client " + (username != null ? username : "unknown") + " disconnected.");
            } finally {
                if (username != null) {
                    broadcastSystem(username + " has left the chat.", this);
                    removeUser(username);
                    System.out.println("System: " + username + " left. Online: " + users.size());
                }
                cleanup();
            }
        }

        private void sendError(String message) {
            try {
                JSONObject err = new JSONObject();
                err.put("type", "error");
                err.put("content", message);
                out.println(err.toString());
            } catch (Exception e) {
                // ignore if output stream already closed
            }
        }

        private void sendUserList() {
            JSONObject listMsg = new JSONObject();
            listMsg.put("type", "userlist");
            listMsg.put("users", getUserNames());
            sendMessage(listMsg.toString());
        }

        private void handlePublicMessage(JSONObject msg) {
            String content = msg.optString("content", "").trim();
            if (content.isEmpty()) return;
            JSONObject broadcastMsg = new JSONObject();
            broadcastMsg.put("type", "message");
            broadcastMsg.put("from", username);
            broadcastMsg.put("content", content);
            broadcast(broadcastMsg, null); // send to everyone including sender for echo
        }

        private void handlePrivateMessage(JSONObject msg) {
            String to = msg.optString("to", "").trim();
            String content = msg.optString("content", "").trim();
            if (to.isEmpty() || content.isEmpty()) {
                sendError("Private message must specify recipient and content.");
                return;
            }
            ClientHandler target = getUser(to);
            if (target == null) {
                sendError("User '" + to + "' not found.");
                return;
            }
            JSONObject pm = new JSONObject();
            pm.put("type", "private");
            pm.put("from", username);
            pm.put("content", content);
            target.sendMessage(pm.toString());
            // Also send a confirmation to the sender
            pm.put("type", "private_sent");
            pm.put("to", to);
            sendMessage(pm.toString());
        }

        void sendMessage(String msg) {
            if (out != null) {
                out.println(msg);
            }
        }

        private void cleanup() {
            try {
                if (in != null) in.close();
                if (out != null) out.close();
                if (socket != null && !socket.isClosed()) socket.close();
            } catch (IOException e) {
                System.err.println("⚠️ Error closing client resources: " + e.getMessage());
            }
        }
    }
}
