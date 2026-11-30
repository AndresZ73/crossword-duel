package com.example.crossword.server;

import com.example.crossword.common.Message;
import com.google.gson.Gson;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

public class PlayerConnection {
    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final Gson gson = new Gson();
    private final int number;
    private final GameRoom room;
    private volatile boolean ready;
    private volatile int score;
    private volatile boolean finished;

    public PlayerConnection(Socket socket, int number, GameRoom room) throws IOException {
        this.socket = socket;
        this.number = number;
        this.room = room;
        in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
        out = new PrintWriter(socket.getOutputStream(), true);
    }

    public void run() {
        send(Message.of("WELCOME"));
        try {
            String line;
            while ((line = in.readLine()) != null) {
                Message message = gson.fromJson(line, Message.class);
                if (message == null || message.type == null) continue;
                if (message.type.equals("READY")) room.setReady(this);
                if (message.type.equals("ANSWER")) room.submit(this, message.wordIndex, message.answer);
            }
        } catch (Exception e) {
            System.out.println("Jugador " + number + " se desconectó.");
        } finally {
            room.disconnected(this);
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    public synchronized void send(Message message) {
        out.println(gson.toJson(message));
    }

    public int getNumber() { return number; }
    public int getScore() { return score; }
    public void addScore(int points) { score += points; }
    public boolean isReady() { return ready; }
    public void setReady(boolean ready) { this.ready = ready; }
    public boolean isFinished() { return finished; }
    public void setFinished(boolean finished) { this.finished = finished; }
}
