package com.example.crossword.server;

import com.example.crossword.common.Message;
import com.google.gson.Gson;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

// Keeping each socket with its player lets room broadcasts reach the right client.
public class PlayerConnection {
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final Gson gson = new Gson();
    private int number;
    private final GameRoom room;
    private String name;
    private boolean ready;
    private int score;

    public PlayerConnection(Socket socket, GameRoom room) throws IOException {
        this.socket = socket;
        this.room = room;
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        out = new PrintWriter(socket.getOutputStream(), true);
    }

    // Validates JOIN, registers the player, then routes each later command to the room.
    // The finally block releases the slot only if registration succeeded.
    public void run() {
        boolean joined = false;
        try {
            String line = in.readLine();
            Message joinMessage = gson.fromJson(line, Message.class);
            String requestedName = "";
            if (joinMessage != null && joinMessage.name != null) {
                requestedName = joinMessage.name.trim();
            }
            if (joinMessage == null || !"JOIN".equals(joinMessage.type)
                    || requestedName.isEmpty() || requestedName.length() > 20) {
                sendError("Enter a username with 1 to 20 characters.");
                return;
            }
            name = requestedName;
            if (!room.add(this)) {
                sendError("The room is full or a game is in progress.");
                return;
            }
            joined = true;
            Message welcome = new Message("WELCOME");
            welcome.player = number;
            send(welcome);

            while ((line = in.readLine()) != null) {
                Message message = gson.fromJson(line, Message.class);
                if (message == null || message.type == null) continue;
                if (message.type.equals("READY")) {
                    room.setReady(this);
                } else if (message.type.equals("ANSWER")) {
                    room.submit(this, message.wordIndex, message.answer);
                } else if (message.type.equals("SKIP")) {
                    room.skip(this);
                }
            }
        } catch (Exception e) {
            System.out.println(name == null ? "A client disconnected." : name + " disconnected.");
        } finally {
            if (joined) room.disconnected(this);
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    // Room broadcasts and the timer can write at the same time; keep JSON lines intact.
    public synchronized void send(Message message) {
        out.println(gson.toJson(message));
    }

    private void sendError(String text) {
        Message error = new Message("ERROR");
        error.text = text;
        send(error);
    }

    public int getNumber() {
        return number;
    }

    public void setNumber(int number) {
        this.number = number;
    }

    public String getName() {
        return name;
    }

    public int getScore() {
        return score;
    }

    public void setScore(int score) {
        this.score = score;
    }

    public void addScore(int points) {
        score += points;
    }

    public boolean isReady() {
        return ready;
    }

    public void setReady(boolean ready) {
        this.ready = ready;
    }
}
