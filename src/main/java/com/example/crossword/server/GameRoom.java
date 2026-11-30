package com.example.crossword.server;

import com.example.crossword.common.Message;
import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GameRoom {
    private final List<Crossword> pool;
    private final PlayerConnection[] players = new PlayerConnection[2];
    private final Set<Integer>[] solvedWords = new Set[]{new HashSet<>(), new HashSet<>()};
    private final long[] endTimes = new long[2];
    private final int[] playerRound = new int[2];
    private List<Crossword> rounds;
    private boolean playing;
    private boolean tieBreaker;

    public GameRoom(List<Crossword> pool) { this.pool = pool; }

    public synchronized boolean add(PlayerConnection player) {
        int slot = player.getNumber() - 1;
        if (players[slot] != null) return false;
        players[slot] = player;
        broadcastStatus("Jugador " + player.getNumber() + " conectado. " + (players[0] == null || players[1] == null ? "Esperando al otro jugador." : "Los dos jugadores están conectados."));
        if (players[0] != null && players[1] != null) broadcastStatus("Los dos jugadores están conectados. Pulsen Listo para comenzar.");
        return true;
    }

    public synchronized void setReady(PlayerConnection player) {
        if (playing) return;
        player.setReady(true);
        broadcastStatus("Jugador " + player.getNumber() + " está listo.");
        if (players[0] != null && players[1] != null && players[0].isReady() && players[1].isReady()) startGame(false);
    }

    private void startGame(boolean extra) {
        playing = true;
        tieBreaker = extra;
        List<Crossword> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled);
        rounds = new ArrayList<>(shuffled.subList(0, extra ? 1 : 3));
        for (int i = 0; i < 2; i++) {
            solvedWords[i].clear();
            playerRound[i] = 0;
            players[i].setFinished(false);
            if (!extra) players[i].addScore(0);
        }
        sendRound(players[0]);
        sendRound(players[1]);
        for (int i = 0; i < 2; i++) endTimes[i] = System.currentTimeMillis() + 180_000;
        new Thread(this::countdown, "game-timer").start();
    }

    private void sendRound(PlayerConnection player) {
        int index = player.getNumber() - 1;
        Message m = Message.of("ROUND");
        m.crossword = rounds.get(playerRound[index]);
        m.round = playerRound[index] + 1;
        m.text = tieBreaker ? "Desempate" : "Crossword " + (playerRound[index] + 1) + " de 3";
        player.send(m);
        broadcastScores();
    }

    public synchronized void submit(PlayerConnection player, int index, String answer) {
        if (!playing || player.isFinished() || answer == null || index < 0) return;
        int playerIndex = player.getNumber() - 1;
        Crossword crossword = rounds.get(playerRound[playerIndex]);
        if (index >= crossword.words.size() || solvedWords[playerIndex].contains(index)) return;
        WordEntry word = crossword.words.get(index);
        if (!word.answer.equalsIgnoreCase(answer.trim().replace(" ", ""))) {
            Message wrong = Message.of("RESULT");
            wrong.text = "Respuesta incorrecta.";
            wrong.wordIndex = -1;
            player.send(wrong);
            return;
        }
        solvedWords[playerIndex].add(index);
        int seconds = Math.max(0, (int) ((endTimes[player.getNumber() - 1] - System.currentTimeMillis()) / 1000));
        player.addScore(100 + seconds);
        Message correct = Message.of("RESULT");
        correct.text = "¡Correcto! +" + (100 + seconds) + " puntos.";
        correct.wordIndex = index;
        player.send(correct);
        broadcastScores();
        if (solvedWords[playerIndex].size() == crossword.words.size()) advance(player);
    }

    private void advance(PlayerConnection player) {
        if (tieBreaker) {
            endGame("Jugador " + player.getNumber() + " ganó el desempate.");
            return;
        }
        playerRound[player.getNumber() - 1]++;
        if (playerRound[player.getNumber() - 1] == 3) {
            endGame("Jugador " + player.getNumber() + " completó los tres crosswords.");
            return;
        }
        solvedWords[player.getNumber() - 1].clear();
        sendRound(player);
    }

    private void countdown() {
        while (playing) {
            int seconds = (int) ((endTimes[0] - System.currentTimeMillis()) / 1000);
            if (seconds <= 0) break;
            Message timer = Message.of("TIMER");
            timer.seconds = seconds;
            for (PlayerConnection player : players) if (player != null) player.send(timer);
            try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
        }
        synchronized (this) {
            if (!playing) return;
            if (tieBreaker) {
                if (players[0].getScore() == players[1].getScore()) {
                    broadcastStatus("El desempate sigue igualado. Se juega otro crossword extra.");
                    startGame(true);
                } else {
                    int winner = players[0].getScore() > players[1].getScore() ? 1 : 2;
                    endGame("Tiempo del desempate terminado. Ganó el jugador " + winner + ".");
                }
            } else if (players[0].getScore() == players[1].getScore()) {
                broadcastStatus("Empate. Comienza un crossword extra; gana quien lo complete primero.");
                startGame(true);
            } else {
                int winner = players[0].getScore() > players[1].getScore() ? 1 : 2;
                endGame("Tiempo terminado. Ganó el jugador " + winner + " por puntos.");
            }
        }
    }

    private void endGame(String text) {
        playing = false;
        Message end = Message.of("END");
        end.text = text;
        end.scores = new int[]{players[0].getScore(), players[1].getScore()};
        for (PlayerConnection player : players) if (player != null) player.send(end);
    }

    private void broadcastScores() {
        if (players[0] == null || players[1] == null) return;
        Message m = Message.of("SCORES");
        m.scores = new int[]{players[0].getScore(), players[1].getScore()};
        for (PlayerConnection player : players) player.send(m);
    }

    private void broadcastStatus(String text) {
        Message m = Message.of("STATUS");
        m.text = text;
        for (PlayerConnection player : players) if (player != null) player.send(m);
    }

    public synchronized void disconnected(PlayerConnection player) {
        if (playing) endGame("Un jugador se desconectó. La partida terminó.");
        players[player.getNumber() - 1] = null;
    }
}
