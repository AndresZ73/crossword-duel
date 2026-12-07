package com.example.crossword.server;

import com.example.crossword.common.Message;
import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class GameRoom {
    private final List<Crossword> pool;
    private final PlayerConnection[] players = new PlayerConnection[2];
    private final boolean[][] solvedWords = new boolean[2][];
    private final int[] solvedWordCounts = new int[2];
    private final int[] playerRound = new int[2];
    private final boolean[] waiting = new boolean[2];
    private final boolean[] skipped = new boolean[2];
    private List<Crossword> rounds;
    private long endTime;
    private volatile boolean playing;

    public GameRoom(List<Crossword> pool) {
        this.pool = pool;
    }

    public synchronized void add(PlayerConnection player) {
        int slot = player.getNumber() - 1;
        players[slot] = player;
        broadcastLobby();
    }

    public synchronized void setReady(PlayerConnection player) {
        if (playing) return;
        player.setReady(true);
        broadcastLobby();
        if (players[0] != null && players[1] != null && players[0].isReady() && players[1].isReady()) startGame(false);
    }

    private void startGame(boolean isTieBreaker) {
        playing = true;
        List<Crossword> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled);
        rounds = shuffled.subList(0, isTieBreaker ? 1 : 3);
        endTime = System.currentTimeMillis() + 180_000;
        for (int i = 0; i < 2; i++) {
            playerRound[i] = 0;
            waiting[i] = false;
            skipped[i] = false;
            solvedWords[i] = new boolean[rounds.get(0).words.size()];
            solvedWordCounts[i] = 0;
        }
        sendRound(players[0]);
        sendRound(players[1]);
        long gameEndTime = endTime;
        new Thread(() -> countdown(gameEndTime), "game-timer").start();
    }

    private void sendRound(PlayerConnection player) {
        int index = player.getNumber() - 1;
        Message m = new Message("ROUND");
        m.crossword = rounds.get(playerRound[index]);
        m.text = rounds.size() == 1 ? "Tiebreaker" : "Crossword " + (playerRound[index] + 1) + " of 3";
        player.send(m);
        broadcastScores();
    }

    public synchronized void submit(PlayerConnection player, int index, String answer) {
        if (!playing || System.currentTimeMillis() >= endTime || answer == null || index < 0) return;
        int playerIndex = player.getNumber() - 1;
        if (waiting[playerIndex]) return;
        Crossword crossword = rounds.get(playerRound[playerIndex]);
        if (index >= crossword.words.size() || solvedWords[playerIndex][index]) return;
        WordEntry word = crossword.words.get(index);
        if (!word.answer.equalsIgnoreCase(answer.trim().replace(" ", ""))) {
            Message wrong = new Message("RESULT");
            wrong.text = "Wrong answer.";
            wrong.wordIndex = -1;
            player.send(wrong);
            return;
        }
        solvedWords[playerIndex][index] = true;
        solvedWordCounts[playerIndex]++;
        int seconds = Math.max(0, (int) ((endTime - System.currentTimeMillis()) / 1000));
        int points = 100 + seconds;
        player.addScore(points);
        Message correct = new Message("RESULT");
        correct.text = "Correct! +" + points + " points.";
        correct.wordIndex = index;
        player.send(correct);
        broadcastScores();
        if (solvedWordCounts[playerIndex] == crossword.words.size()) advance(player, true);
    }

    public synchronized void skip(PlayerConnection player) {
        if (!playing || System.currentTimeMillis() >= endTime) return;
        int playerIndex = player.getNumber() - 1;
        if (!waiting[playerIndex]) advance(player, false);
    }

    private void advance(PlayerConnection player, boolean completed) {
        int playerIndex = player.getNumber() - 1;
        if (rounds.size() == 1) {
            String text = completed ? "You finished the tiebreaker. Waiting for the other player."
                    : "You skipped the tiebreaker. Waiting for the other player.";
            waitForOther(player, text, !completed);
            finishIfBothWaiting();
            return;
        }
        playerRound[playerIndex]++;
        if (playerRound[playerIndex] == rounds.size()) {
            String text = completed ? "You finished all three crosswords. Waiting for the other player."
                    : "You skipped the last crossword. Waiting for the other player.";
            waitForOther(player, text, !completed);
            finishIfBothWaiting();
            return;
        }
        solvedWords[playerIndex] = new boolean[rounds.get(playerRound[playerIndex]).words.size()];
        solvedWordCounts[playerIndex] = 0;
        sendRound(player);
    }

    private void waitForOther(PlayerConnection player, String text, boolean wasSkipped) {
        int playerIndex = player.getNumber() - 1;
        waiting[playerIndex] = true;
        skipped[playerIndex] = wasSkipped;
        Message wait = new Message("WAIT");
        wait.text = text;
        player.send(wait);
    }

    private void finishIfBothWaiting() {
        if (!waiting[0] || !waiting[1]) return;
        if (players[0].getScore() == players[1].getScore()) {
            if (rounds.size() == 1 && skipped[0] && skipped[1]) {
                endGame("The game ended in a tie because both players skipped the tiebreaker.");
            } else {
                broadcastStatus("The score is tied. Starting another tiebreaker crossword.");
                startGame(true);
            }
        } else {
            PlayerConnection winner = players[0].getScore() > players[1].getScore() ? players[0] : players[1];
            endGame(winner.getName() + " wins by score.");
        }
    }

    private void countdown(long gameEndTime) {
        while (playing) {
            int seconds = (int) ((gameEndTime - System.currentTimeMillis()) / 1000);
            if (seconds <= 0) break;
            Message timer = new Message("TIMER");
            timer.seconds = seconds;
            for (PlayerConnection player : players) if (player != null) player.send(timer);
            try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
        }
        synchronized (this) {
            if (!playing || gameEndTime != endTime) return;
            if (players[0].getScore() == players[1].getScore()) {
                broadcastStatus("The score is tied. Starting another tiebreaker crossword.");
                startGame(true);
            } else {
                PlayerConnection winner = players[0].getScore() > players[1].getScore() ? players[0] : players[1];
                String result;
                if (rounds.size() == 1) {
                    result = "Tiebreaker time is up. " + winner.getName() + " wins.";
                } else {
                    result = "Time is up. " + winner.getName() + " wins by score.";
                }
                endGame(result);
            }
        }
    }

    private void endGame(String text) {
        playing = false;
        Message end = new Message("END");
        end.text = text;
        for (PlayerConnection player : players) if (player != null) player.send(end);
    }

    private void broadcastScores() {
        if (players[0] == null || players[1] == null) return;
        Message m = new Message("SCORES");
        m.scores = new int[]{players[0].getScore(), players[1].getScore()};
        m.names = new String[]{players[0].getName(), players[1].getName()};
        for (PlayerConnection player : players) player.send(m);
    }

    private void broadcastLobby() {
        Message m = new Message("LOBBY");
        m.names = new String[2];
        m.readyStatus = new boolean[2];
        for (int i = 0; i < 2; i++) {
            if (players[i] != null) {
                m.names[i] = players[i].getName();
                m.readyStatus[i] = players[i].isReady();
            }
        }
        for (PlayerConnection player : players) {
            if (player != null) player.send(m);
        }
    }

    private void broadcastStatus(String text) {
        Message m = new Message("STATUS");
        m.text = text;
        for (PlayerConnection player : players) if (player != null) player.send(m);
    }

    public synchronized void disconnected(PlayerConnection player) {
        boolean wasPlaying = playing;
        if (wasPlaying) {
            PlayerConnection winner = players[1 - (player.getNumber() - 1)];
            endGame(winner.getName() + " wins because " + player.getName() + " disconnected.");
        }
        players[player.getNumber() - 1] = null;
        if (!wasPlaying) broadcastLobby();
    }
}
