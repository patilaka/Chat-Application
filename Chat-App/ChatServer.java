import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class ChatServer {
    private static final Set<ClientHandler> clients = Collections.synchronizedSet(new HashSet<>());
    
    private static final ExecutorService threadPool = Executors.newCachedThreadPool();

    public static void main(String[] args) {
        System.out.println("🚀 Server starting on port 5000...");
        try (ServerSocket serverSocket = new ServerSocket(5000)) {
            System.out.println("✅ Server started. Waiting for clients...");

            while (true) {
                Socket clientSocket = serverSocket.accept();
                System.out.println("🔌 New connection from: " + clientSocket.getRemoteSocketAddress());

                ClientHandler handler = new ClientHandler(clientSocket);
                clients.add(handler);
                
                threadPool.execute(handler);
            }
        } catch (IOException e) {
            System.err.println("❌ Server socket error: " + e.getMessage());
        } finally {
            threadPool.shutdown();
        }
    }

    static void broadcast(String message, ClientHandler exclude) {
        synchronized (clients) {
            for (ClientHandler client : clients) {
                if (client != exclude) {
                    client.sendMessage(message);
                }
            }
        }
    }

    static void removeClient(ClientHandler client) {
        clients.remove(client);
        System.out.println("System: A client disconnected. Total clients remaining: " + clients.size());
    }

    static class ClientHandler implements Runnable {
        private final Socket socket;
        private PrintWriter out;
        private BufferedReader in;
        private String clientAddress;

        public ClientHandler(Socket socket) {
            this.socket = socket;
            try {
                this.clientAddress = socket.getRemoteSocketAddress().toString();
                this.out = new PrintWriter(socket.getOutputStream(), true);
                this.in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            } catch (IOException e) {
                System.err.println("❌ Error initializing client streams: " + e.getMessage());
            }
        }

        @Override
        public void run() {
            try {
                if (out != null) {
                    out.println("✅ Welcome to the chat! Connected via " + clientAddress);
                }

                String message;
                while (in != null && (message = in.readLine()) != null) {
                    System.out.println("📨 [" + clientAddress + "]: " + message);
                    ChatServer.broadcast("[" + clientAddress + "]: " + message, this);
                }
            } catch (IOException e) {
                System.out.println("❗ Client " + clientAddress + " encountered connection drop.");
            } finally {
                cleanup();
            }
        }

        public void sendMessage(String message) {
            if (out != null) {
                out.println(message);
            }
        }

        private void cleanup() {
            ChatServer.removeClient(this);
            try {
                if (in != null) in.close();
                if (out != null) out.close();
                if (socket != null && !socket.isClosed()) socket.close();
            } catch (IOException e) {
                System.err.println("⚠️ Error closing handler resources: " + e.getMessage());
            }
        }
    }
}