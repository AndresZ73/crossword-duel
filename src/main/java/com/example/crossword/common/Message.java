package com.example.crossword.common;

import com.example.crossword.model.Crossword;

// Shared format keeps client and server messages consistent over the socket.
public class Message {
    public String type;
    public String text;
    public String name;
    public String[] names;
    public boolean[] readyStatus;
    public int player;
    public int seconds;
    public int wordIndex;
    public String answer;
    public Crossword crossword;
    public int[] scores;

    // Used by Gson when it reads a message from JSON.
    public Message() {
    }

    public Message(String type) {
        this.type = type;
    }
}
