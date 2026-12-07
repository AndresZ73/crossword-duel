package com.example.crossword.common;

import com.example.crossword.model.Crossword;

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

    public Message() {
    }

    public Message(String type) {
        this.type = type;
    }
}
