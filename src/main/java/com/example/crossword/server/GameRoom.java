package com.example.crossword.server;

import com.example.crossword.common.Message;
import com.example.crossword.model.Crossword;
import com.example.crossword.model.WordEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Connection threads and the timer share this state, so player actions are synchronized.
public class GameRoom {
    private final List<Crossword> pool;
    private final PlayerConnection[] players = new PlayerConnection[2];
    private final boolean[][] solvedWords = new boolean[2][];
    private final int[] solvedWordCounts = new int[2];
    private final int[] playerRound = new int[2];
    private final boolean[] waiting = new boolean[2];
    private final boolean[] skipped = new boolean[2];
    // Stops a tiebreaker from repeating a puzzle from the same match.
    private final List<Crossword> usedCrosswords = new ArrayList<>();
    private List<Crossword> rounds;
    private long endTime;
    private boolean playing;

    public GameRoom(List<Crossword> pool) {
        this.pool = pool;
    }

    // Rejects joins during a match or when both slots are full; otherwise assigns a slot.
    public synchronized boolean add(PlayerConnection player) {
        if (playing) return false;
        int slot = players[0] == null ? 0 : players[1] == null ? 1 : -1;
        if (slot < 0) return false;
        player.setNumber(slot + 1);
        players[slot] = player;
        broadcastLobby();
        return true;
    }

    // Marks this player ready and starts the match once both players are ready.
    // The lock prevents simultaneous READY messages from starting the match twice.
    public synchronized void setReady(PlayerConnection player) {
        if (playing) return;
        player.setReady(true);
        broadcastLobby();
        if (players[0] != null && players[1] != null && players[0].isReady() && players[1].isReady()) startGame(false);
    }

    // Starts a normal three-round match or a one-round tiebreaker.
    // New matches reset scores; tiebreakers keep scores and use an unused puzzle when possible.
    // Both paths reset each player's round state and start a timer for the new deadline.
    private void startGame(boolean isTieBreaker) {
        playing = true;
        if (!isTieBreaker) {
            players[0].setScore(0);
            players[1].setScore(0);
        }
        // Shuffle a copy so the original pool remains available for later games.
        List<Crossword> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled);
        if (isTieBreaker) {
            shuffled.removeAll(usedCrosswords);
            if (shuffled.isEmpty()) {
                // Reuse the pool only if repeated ties have used every puzzle.
                shuffled = new ArrayList<>(pool);
                Collections.shuffle(shuffled);
            }
        } else {
            usedCrosswords.clear();
        }
        rounds = shuffled.subList(0, isTieBreaker ? 1 : 3);
        usedCrosswords.addAll(rounds);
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
        sendScores(player);
    }

    // Checks the current word on the server, awards points once, and advances when all words are solved.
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
        // Use the match deadline so faster answers earn more points.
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

    // Loads the next puzzle or marks the player as waiting after the last puzzle.
    // Tiebreakers have no next round, so the player waits for the opponent there too.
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

    // Runs after both players finish or skip; compares scores and starts a tiebreaker if needed.
    // If both skip the tiebreaker, it ends in a tie instead of starting an endless loop.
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

    // Sends timer updates from a background thread and resolves the match at the deadline.
    // The deadline check prevents an older timer from ending a later tiebreaker or replay.
    private void countdown(long gameEndTime) {
        while (true) {
            int seconds;
            PlayerConnection[] connectedPlayers;
            synchronized (this) {
                if (!playing || gameEndTime != endTime) return;
                seconds = (int) ((gameEndTime - System.currentTimeMillis()) / 1000);
                if (seconds <= 0) break;
                // Snapshot under the room lock; disconnects may change the player slots.
                connectedPlayers = players.clone();
            }

            Message timer = new Message("TIMER");
            timer.seconds = seconds;
            for (PlayerConnection player : connectedPlayers) if (player != null) player.send(timer);
            try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
        }
        synchronized (this) {
            // Verify the deadline under the room lock; a newer game may have replaced it.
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

    // Stops the match, clears Ready, then sends the result and refreshed lobby state.
    private void endGame(String text) {
        playing = false;
        // Both players must confirm before the next match can start.
        for (PlayerConnection player : players) {
            if (player != null) player.setReady(false);
        }
        Message end = new Message("END");
        end.text = text;
        for (PlayerConnection player : players) if (player != null) player.send(end);
        broadcastLobby();
    }

    private void broadcastScores() {
        if (players[0] == null || players[1] == null) return;
        sendScores(players[0]);
        sendScores(players[1]);
    }

    private void sendScores(PlayerConnection player) {
        // A new client view needs totals from the earlier rounds as well.
        Message m = new Message("SCORES");
        m.scores = new int[]{players[0].getScore(), players[1].getScore()};
        m.names = new String[]{players[0].getName(), players[1].getName()};
        player.send(m);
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

    // Removes the disconnected player and frees the slot for a replacement.
    // During a match, the remaining player wins; the identity check protects a reused slot.
    public synchronized void disconnected(PlayerConnection player) {
        int index = player.getNumber() - 1;
        if (players[index] != player) return;
        PlayerConnection other = players[1 - index];
        if (other != null) other.setReady(false);
        boolean wasPlaying = playing;
        if (wasPlaying) {
            if (other != null) {
                players[index] = null;
                endGame(other.getName() + " wins because " + player.getName() + " disconnected.");
                return;
            }
        }
        players[index] = null;
        broadcastLobby();
    }
}
